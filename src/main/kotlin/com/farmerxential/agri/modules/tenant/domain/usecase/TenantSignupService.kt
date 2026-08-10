package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.enums.TenantType
import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.TenantSignupRequest
import com.farmerxential.agri.modules.tenant.dto.request.TenantSignupResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

interface TenantSignupService {
    suspend fun signup(request: TenantSignupRequest): TenantSignupResponse
}

/**
 * Public, unauthenticated organisation sign-up.
 *
 * This replaces the old public `/auth/register`, which took its tenant from the `X-Tenant` header —
 * so an anonymous visitor was placed inside whichever tenant that header named, in practice the
 * platform's own. A user only means anything inside an organisation, so the organisation is what
 * gets registered.
 *
 * Nothing here grants access: the tenant is created PENDING and [AuthServiceImpl] refuses login for
 * any tenant that is not ACTIVE. Approval is a platform-owner action.
 */
@Service
class TenantSignupServiceImpl(
    private val tenantManagementService: TenantManagementService,
    private val userRepository: UserRepositoryPort,
    private val roleRepository: RoleRepositoryPort
) : TenantSignupService {

    private val logger = LoggerFactory.getLogger(TenantSignupServiceImpl::class.java)

    @Transactional
    override suspend fun signup(request: TenantSignupRequest): TenantSignupResponse {
        // PLATFORM is the tenant type that owns the whole system. Letting a public form choose it
        // would let anyone self-register as the platform.
        val type = if (request.type == TenantType.PLATFORM) TenantType.COMPANY else request.type

        val tenant = tenantManagementService.signupTenant(
            name = request.organisationName.trim(),
            type = type,
            email = request.organisationEmail,
            location = request.location
        )
        val tenantId = tenant.id ?: throw IllegalStateException("Tenant was created without an id")

        val email = request.email.trim().lowercase()
        if (userRepository.findByTenantIdAndEmail(tenantId, email) != null) {
            throw IllegalArgumentException("This email address is already registered")
        }

        val owner = userRepository.save(
            User(
                tenantId = tenantId,
                firstName = request.firstName.trim(),
                lastName = request.lastName.trim(),
                email = email,
                phone = request.phone.trim(),
                // Hashed on the way in like every other credential — the plaintext never leaves
                // this method.
                passwordHash = PasswordUtils.hashPassword(request.password),
                // Not "disabled": the tenant's PENDING state is what blocks login. Two independent
                // switches meaning the same thing is how one of them ends up forgotten on approval.
                status = "active"
            )
        )

        // The role set was seeded when the tenant was created, so OWNER resolves within this
        // tenant — not another one, which is what the old unscoped lookup did.
        val ownerRole = roleRepository.findByTenantIdAndName(tenantId, RoleEnum.OWNER.name)
            ?: throw IllegalStateException("OWNER role missing for newly created tenant $tenantId")
        roleRepository.assignUserRole(owner.id!!, ownerRole.id!!)

        logger.info("Organisation signup: ${tenant.name} (${tenant.slug}) pending approval, owner ${owner.id}")

        return TenantSignupResponse(
            organisationName = tenant.name,
            status = tenant.status.name,
            message = "Your organisation has been registered and is awaiting approval. " +
                "You will be able to sign in once it has been approved."
        )
    }
}

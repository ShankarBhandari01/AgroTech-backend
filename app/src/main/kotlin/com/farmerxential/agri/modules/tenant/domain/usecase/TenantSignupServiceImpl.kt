package com.farmerxential.agri.modules.tenant.domain.usecase

import org.springframework.transaction.reactive.TransactionalOperator
import org.springframework.transaction.reactive.executeAndAwait
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import com.farmerxential.agri.contracts.tenant.TenantSignup
import com.farmerxential.agri.contracts.tenant.TenantSignupRequest
import com.farmerxential.agri.contracts.tenant.TenantSignupResponse
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.Locale.getDefault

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
    private val tenantService: TenantService,
    private val userRepository: UserRepositoryPort,
    private val roleRepository: RoleRepositoryPort,
    private val transactionalOperator: TransactionalOperator
) : TenantSignup {

    private val logger = LoggerFactory.getLogger(TenantSignupServiceImpl::class.java)

    /**
     * Platform scope wraps the transaction, and the order is the whole point.
     *
     * `TenantScopedConnectionFactory.applyScope` reads the scope from the Reactor context when the
     * CONNECTION IS CREATED, and a `@Transactional` method creates its connection at entry — so a
     * scope declared inside the method body arrives too late to stamp a connection already bound to
     * the transaction. Signing up wrote to `roles`, `tenant_settings`, `reference_counters` and
     * `users`, every one of them put under row-level security by V36, on a connection carrying
     * neither a tenant nor platform scope. Every write was refused. Organisation sign-up has been
     * broken since 2026-08-12 and nobody noticed, because no tenant had been created since.
     *
     * Platform scope rather than a tenant scope because sign-up genuinely has no tenant to act for:
     * it creates one from nothing, and reads the PLATFORM tenant's role template on the way. This
     * is the same inherently cross-tenant case V36's comment describes for invite tokens.
     *
     * The transaction is opened programmatically instead of by annotation because the scope has to
     * be established first, and a `@Transactional` method calling itself does not go through the
     * proxy. Atomicity is unchanged: a failure anywhere still rolls the whole sign-up back rather
     * than leaving an organisation with no owner.
     *
     * The business flow is deliberately untouched — a public self-registration still creates the
     * organisation PENDING and lands in the approval queue.
     */
    override suspend fun signup(request: TenantSignupRequest): TenantSignupResponse =
        TenantContext.withPlatformScope {
            transactionalOperator.executeAndAwait { doSignup(request) }
        }

    private suspend fun doSignup(request: TenantSignupRequest): TenantSignupResponse {
        // PLATFORM is the tenant type that owns the whole system. Letting a public form choose it
        // would let anyone self-register as the platform.
        val type = if (request.type == TenantType.PLATFORM) TenantType.COMPANY else request.type
        if (request.organisationEmail.isNullOrBlank()) throw IllegalArgumentException("Email is required")

        // SELF_REGISTERED is what makes this PENDING, refuses any code the form might carry, and
        // keeps the slug-clash message vague. One argument, because one fact decides all three.
        val tenant = tenantService.createTenant(
            CreateTenantRequest(
                name = request.organisationName.trim(),
                type = type,
                email = request.organisationEmail!!.lowercase(getDefault()),
                location = request.location,
            ),
            TenantOrigin.SELF_REGISTERED,
        )
        val tenantId = tenant.id ?: throw IllegalStateException("Tenant was created without an id")

        // From here on the work belongs to the organisation that was just created — the owner user
        // and its role both land in tenant-isolated tables, and sign-up is unauthenticated so there
        // is no JWT to infer the tenant from.
        return TenantContext.withTenant(tenantId.toString()) { createOwner(request, tenant, tenantId) }
    }

    private suspend fun createOwner(
        request: TenantSignupRequest,
        tenant: com.farmerxential.agri.modules.tenant.domain.model.Tenant,
        tenantId: java.util.UUID,
    ): TenantSignupResponse {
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

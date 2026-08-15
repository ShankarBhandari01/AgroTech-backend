package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.exception.TenantNotFoundException
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.model.TenantCode
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantManageRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantManageRequest
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

interface TenantManagementService {
    suspend fun listTenants(page: Int, limit: Int, search: String?, status: TenantStatus?, type: TenantType?): PagedResponse<TenantManageSummary>
    suspend fun getTenantById(id: UUID): TenantManageSummary
    suspend fun createTenant(request: CreateTenantManageRequest): Tenant

    /** Public organisation sign-up — creates the tenant PENDING approval. */
    suspend fun signupTenant(name: String, type: TenantType, email: String? = null, location: String? = null): Tenant
    suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant
    suspend fun updateTenantStatus(id: UUID, status: TenantStatus): Tenant
    suspend fun deleteTenant(id: UUID)
}

/**
 * Backs the SUPER_ADMIN/OWNER-only /admin-dashboard/tenants-manage endpoints — distinct from
 * the plain self-service TenantService (which only handles lookup/self-registration). Matches
 * Nest's split between TenantService and AdminDashboardService's tenant-manage-* methods
 * (both ultimately backed by the same TenantRepository there; here the same TenantRepositoryPort
 * is extended with the filtered/paginated queries those admin views need).
 */
@Service
class TenantManagementServiceImpl(
    private val tenantRepository: TenantRepositoryPort,
    private val userRepository: UserRepositoryPort,
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val roleRepository: RoleRepositoryPort,
    private val auditLogRepository: AuditLogRepositoryPort
) : TenantManagementService {

    override suspend fun listTenants(
        page: Int,
        limit: Int,
        search: String?,
        status: TenantStatus?,
        type: TenantType?
    ): PagedResponse<TenantManageSummary> {
        val offset = (page - 1) * limit
        val tenants = tenantRepository.findAllFiltered(status?.name, type?.name, search, limit, offset).toList()
        val total = tenantRepository.countAllFiltered(status?.name, type?.name, search)
        val summaries = tenants.map { it.toSummary(userRepository.countByTenantId(it.id!!)) }
        return PagedResponse(summaries, page, limit, total)
    }

    override suspend fun getTenantById(id: UUID): TenantManageSummary {
        val tenant = tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        return tenant.toSummary(userRepository.countByTenantId(id))
    }

    override suspend fun createTenant(request: CreateTenantManageRequest): Tenant {
        val slug = slugify(request.slug ?: request.name)
        val existing = tenantRepository.findBySlug(slug)
        if (existing != null) {
            throw IllegalArgumentException("Tenant with slug $slug already exists")
        }
        val code = resolveTenantCode(request.code, slug)
        val tenant = tenantRepository.insertTenant(
            request.name, slug, code, TenantStatus.ACTIVE.name, request.type.name,
            request.email?.trim()?.lowercase(), request.location?.trim()
        )
        seedRoles(tenant)
        return tenant
    }

    /**
     * Self-service organisation sign-up. Same creation path as the admin route, but the tenant
     * starts PENDING: its users cannot log in until the platform owner approves it.
     */
    override suspend fun signupTenant(name: String, type: TenantType, email: String?, location: String?): Tenant {
        val slug = slugify(name)
        // Deliberately vague to the caller upstream: telling an anonymous visitor which
        // organisation names are already registered is free reconnaissance.
        if (tenantRepository.findBySlug(slug) != null) {
            throw IllegalArgumentException("An organisation with this name is already registered")
        }
        val code = resolveTenantCode(null, slug)
        val tenant = tenantRepository.insertTenant(
            name, slug, code, TenantStatus.PENDING.name, type.name,
            email?.trim()?.lowercase(), location?.trim()
        )
        seedRoles(tenant)
        return tenant
    }

    /**
     * A tenant with no roles is unusable — nobody in it can be assigned one — so this runs on every
     * creation path rather than being left to whoever remembers. Failing loudly is deliberate: a
     * half-created organisation that looks fine until the first user is added is worse than an
     * error at creation time.
     */
    private suspend fun seedRoles(tenant: Tenant) {
        val tenantId = tenant.id ?: throw IllegalStateException("Tenant was created without an id")
        val seeded = roleRepository.seedRolesForTenant(tenantId)
        if (seeded == 0) {
            throw IllegalStateException(
                "No roles were seeded for tenant ${tenant.name}: the PLATFORM tenant has no role template"
            )
        }
    }

    /**
     * An explicit code must be valid and free; otherwise derive [TenantCode.defaultFromSlug] and append
     * the smallest numeric suffix until it is unique.
     */
    private suspend fun resolveTenantCode(requestedCode: String?, slug: String): String {
        if (requestedCode != null) {
            require(TenantCode.isValid(requestedCode)) { "Invalid tenant code: $requestedCode" }
            if (tenantRepository.findByCode(requestedCode) != null) {
                throw IllegalArgumentException("Tenant code $requestedCode is already in use")
            }
            return requestedCode
        }
        val base = TenantCode.defaultFromSlug(slug)
        if (tenantRepository.findByCode(base) == null) return base
        var n = 1
        while (tenantRepository.findByCode(TenantCode.withSuffix(base, n)) != null) n++
        return TenantCode.withSuffix(base, n)
    }

    override suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant {
        val existing = tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        return tenantRepository.updateTenantRow(
            id = id,
            name = request.name ?: existing.name,
            slug = request.slug?.let { slugify(it) } ?: existing.slug,
            status = existing.status.name,
            type = (request.type ?: existing.type).name,
            email = request.email?.trim()?.lowercase(),
            location = request.location?.trim()
        ) ?: throw TenantNotFoundException("Tenant not found: $id")
    }

    override suspend fun updateTenantStatus(id: UUID, status: TenantStatus): Tenant {
        val existing = tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        return tenantRepository.updateTenantRow(
            id = id,
            name = existing.name,
            slug = existing.slug,
            status = status.name,
            type = existing.type.name,
            // null => COALESCE keeps what is stored; a status change must not touch contact details.
            email = null,
            location = null
        ) ?: throw TenantNotFoundException("Tenant not found: $id")
    }

    // Hard cascading delete, matching Nest's TenantRepository.deleteTenant exactly (settings ->
    // activity logs -> users -> roles -> tenant) rather than using the TenantStatus.DELETED enum
    // value as a soft-delete — the shipped Nest behavior really does remove the rows, and this is
    // a SUPER_ADMIN/OWNER-only admin action, not something reachable by an ordinary user.
    @Transactional
    override suspend fun deleteTenant(id: UUID) {
        tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        tenantSettingsRepository.deleteByTenantId(id)
        auditLogRepository.deleteAllByTenantId(id)
        userRepository.deleteAllByTenantId(id)
        roleRepository.deleteAllByTenantId(id)
        tenantRepository.deleteById(id)
    }

    private fun Tenant.toSummary(usersCount: Long) = TenantManageSummary(
        id = id!!,
        name = name,
        slug = slug,
        code = code,
        status = status,
        type = type,
        createdAt = createdAt,
        updatedAt = updatedAt,
        usersCount = usersCount
    )

    private fun slugify(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
}

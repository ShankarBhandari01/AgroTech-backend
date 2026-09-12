package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.exception.TenantNotFoundException
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantManageRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantManageRequest
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Backs the /admin-dashboard tenant endpoints and public organisation sign-up.
 *
 * Nest split this into a TenantService and AdminDashboardService's tenant-manage-* methods, and
 * that split was carried over here. It bought nothing — both halves wrote to the same table
 * through the same port, and the second create path was the one that skipped role seeding — so
 * they are one class again. See [TenantService].
 */
@Service
class TenantServiceImpl(
    private val tenantRepository: TenantRepositoryPort,
    private val userRepository: UserRepositoryPort,
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val roleRepository: RoleRepositoryPort,
    private val auditLogRepository: AuditLogRepositoryPort,
    private val tenantCodeAllocator: TenantCodeAllocator,
) : TenantService {

    override fun getAllTenants(): Flow<Tenant> = tenantRepository.findAll()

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
        if (tenantRepository.findBySlug(slug) != null) {
            throw IllegalArgumentException("Tenant with slug $slug already exists")
        }
        return create(
            request.name, slug, request.code, TenantStatus.ACTIVE,
            request.type, request.email, request.location
        )
    }

    /**
     * Self-service organisation sign-up. Same creation path as the admin route, but the tenant
     * starts PENDING: its users cannot log in until the platform owner approves it.
     */
    override suspend fun signupTenant(name: String, type: TenantType, email: String?, location: String?): Tenant {
        val slug = slugify(name)
        // Deliberately vague to the caller upstream: telling an anonymous visitor which
        // organisation names are already registered is free reconnaissance. The admin route says
        // plainly which slug clashed, which is why the check sits here and not in [create].
        if (tenantRepository.findBySlug(slug) != null) {
            throw IllegalArgumentException("An organisation with this name is already registered")
        }
        // No caller-supplied code on the public path: a code is a permanent, globally unique handle,
        // not something an anonymous form gets to claim.
        return create(name, slug, null, TenantStatus.PENDING, type, email, location)
    }

    /**
     * What creating an organisation actually is, for both entry points: allocate a code, insert the
     * row, seed the role set.
     *
     * The two routes differ only in the status they start at and whether a code may be requested,
     * so they share this rather than restating it. That is not tidiness — the last time this
     * sequence existed in two copies, one of them omitted [seedRoles] and quietly produced
     * organisations nobody could ever be added to.
     */
    private suspend fun create(
        name: String,
        slug: String,
        requestedCode: String?,
        status: TenantStatus,
        type: TenantType,
        email: String?,
        location: String?,
    ): Tenant {
        rejectPlatformType(type)
        val code = tenantCodeAllocator.allocate(requestedCode, slug)
        val tenant = tenantRepository.insertTenant(
            name, slug, code, status.name, type.name,
            email?.trim()?.lowercase(), location?.trim()
        )
        seedRoles(tenant)
        return tenant
    }

    /**
     * PLATFORM is the tenant type that owns the whole estate: an admin of a PLATFORM tenant passes
     * [com.farmerxential.agri.core.security.Authz.PLATFORM_OWNER], which is the check standing
     * between one organisation and every other one. Minting a second such tenant through the
     * ordinary create form would hand its admins the estate — so no request may choose it.
     *
     * The real platform tenant is installed out of band, by `scripts/seed-platform-owner.sh`
     * against the database directly. Nothing that arrives over HTTP has a legitimate reason to
     * create another, which is why this is a flat refusal rather than a permission check: there is
     * no caller who should pass it, not even the platform owner.
     *
     * Public sign-up quietly downgrades PLATFORM to COMPANY before it ever reaches here, and that
     * stays as it is — an anonymous visitor gets no error message describing the estate's shape.
     * This is the backstop for every authenticated path.
     */
    private fun rejectPlatformType(type: TenantType) {
        if (type == TenantType.PLATFORM) {
            throw IllegalArgumentException("Organisations cannot be created with the PLATFORM type")
        }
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

    override suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant {
        val existing = tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        // Creating a PLATFORM tenant is refused, so promoting one afterwards has to be too —
        // otherwise the guard on create is a formality worth two API calls. An organisation that is
        // ALREADY the platform stays editable: renaming it re-sends its own type, which is a no-op.
        if (request.type == TenantType.PLATFORM && existing.type != TenantType.PLATFORM) {
            rejectPlatformType(request.type)
        }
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

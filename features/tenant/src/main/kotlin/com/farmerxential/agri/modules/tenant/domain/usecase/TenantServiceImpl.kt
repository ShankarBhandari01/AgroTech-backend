package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.exception.TenantNotFoundException
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.contracts.tenant.TenantPurgeParticipant
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.roles.RoleDirectory
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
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

@Service
class TenantServiceImpl(
    private val tenantRepository: TenantRepositoryPort,
    private val userDirectory: UserDirectory,
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val roleDirectory: RoleDirectory,
    private val purgeParticipants: List<TenantPurgeParticipant>,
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
        val summaries = tenants.map { it.toSummary(userDirectory.countInTenant(it.id!!)) }
        return PagedResponse(summaries, page, limit, total)
    }

    override suspend fun getTenantById(id: UUID): TenantManageSummary {
        val tenant = tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        return tenant.toSummary(userDirectory.countInTenant(id))
    }

    override suspend fun createTenant(request: CreateTenantRequest, origin: TenantOrigin): Tenant {
        val selfRegistered = origin == TenantOrigin.SELF_REGISTERED
        val slug = slugify(request.slug ?: request.name)

        if (tenantRepository.findBySlug(slug) != null) {
            throw IllegalArgumentException(
                if (selfRegistered) "An organisation with this name is already registered"
                else "Tenant with slug $slug already exists"
            )
        }

        rejectPlatformType(request.type)

        val requestedCode = request.code.takeUnless { selfRegistered }
        val status = if (selfRegistered) TenantStatus.PENDING else TenantStatus.ACTIVE

        val code = tenantCodeAllocator.allocate(requestedCode, slug)
        val tenant = tenantRepository.insertTenant(
            request.name, slug, code, status.name, request.type.name,
            request.email?.trim()?.lowercase(), request.location?.trim()
        )
        seedRoles(tenant)
        return tenant
    }

    private fun rejectPlatformType(type: TenantType) {
        if (type == TenantType.PLATFORM) {
            throw IllegalArgumentException("Organisations cannot be created with the PLATFORM type")
        }
    }

    private suspend fun seedRoles(tenant: Tenant) {
        val tenantId = tenant.id ?: throw IllegalStateException("Tenant was created without an id")
        val platformTenantId = tenantRepository.findFirstByType(TenantType.PLATFORM.name)?.id
            ?: throw IllegalStateException("No PLATFORM tenant exists to seed roles from")
        val seeded = roleDirectory.seedRolesForTenant(tenantId, platformTenantId)
        if (seeded == 0) {
            throw IllegalStateException(
                "No roles were seeded for tenant ${tenant.name}: the PLATFORM tenant has no role template"
            )
        }
    }

    override suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant {
        val existing = tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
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

    @Transactional
    override suspend fun deleteTenant(id: UUID) {
        tenantRepository.findById(id) ?: throw TenantNotFoundException("Tenant not found: $id")
        tenantSettingsRepository.deleteByTenantId(id)
        purgeParticipants.sortedBy { it.order }.forEach { it.purge(id) }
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

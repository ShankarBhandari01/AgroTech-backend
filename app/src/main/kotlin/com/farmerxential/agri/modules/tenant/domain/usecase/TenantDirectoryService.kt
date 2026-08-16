package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantBrief
import com.farmerxential.agri.contracts.tenant.TenantDirectory
import com.farmerxential.agri.contracts.tenant.TenantPolicy
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * The tenant module's side of [TenantDirectory] — the narrow read surface other features get
 * instead of `TenantRepositoryPort` and `TenantSettingsRepositoryPort`, which are internal.
 *
 * Nothing is computed here. It projects the module's own models onto the contract shapes so that
 * callers keep reading exactly the values they read before this indirection existed.
 */
@Service
class TenantDirectoryService(
    private val tenants: TenantRepositoryPort,
    private val settings: TenantSettingsRepositoryPort,
) : TenantDirectory {

    override suspend fun findTenant(tenantId: UUID): TenantBrief? =
        tenants.findById(tenantId)?.let {
            TenantBrief(id = tenantId, code = it.code, status = it.status, name = it.name, email = it.email)
        }

    override suspend fun policyFor(tenantId: UUID): TenantPolicy? =
        settings.findByTenantId(tenantId)?.let {
            TenantPolicy(autoApproveFarmers = it.autoApproveFarmers, sessionTimeoutMins = it.sessionTimeoutMins)
        }
}

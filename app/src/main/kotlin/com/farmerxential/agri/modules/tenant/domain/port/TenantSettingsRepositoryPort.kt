package com.farmerxential.agri.modules.tenant.domain.port

import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import java.util.UUID

interface TenantSettingsRepositoryPort {
    suspend fun findByTenantId(tenantId: UUID): TenantSettings?
    suspend fun save(settings: TenantSettings): TenantSettings
    suspend fun deleteByTenantId(tenantId: UUID)
}

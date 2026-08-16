package com.farmerxential.agri.modules.tenant.data.repository

import com.farmerxential.agri.modules.tenant.data.entity.TenantSettingsEntity
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface TenantSettingsR2dbcRepository : CoroutineCrudRepository<TenantSettingsEntity, UUID> {
    suspend fun findByTenantId(tenantId: UUID): TenantSettingsEntity?

    suspend fun deleteByTenantId(tenantId: UUID)
}

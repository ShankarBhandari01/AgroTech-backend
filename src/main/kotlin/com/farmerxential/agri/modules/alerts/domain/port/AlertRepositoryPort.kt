package com.farmerxential.agri.modules.alerts.domain.port

import com.farmerxential.agri.modules.alerts.domain.model.Alert
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface AlertRepositoryPort {
    /** Active/acknowledged alerts for the tenant, most-severe first. */
    fun findActiveForTenant(tenantId: UUID): Flow<Alert>

    /** All alerts for the tenant (any status), newest first — for trend/analytics. */
    fun findAllForTenant(tenantId: UUID): Flow<Alert>

    suspend fun findByIdAndTenantId(id: UUID, tenantId: UUID): Alert?

    suspend fun save(tenantId: UUID, alert: Alert): Alert

    suspend fun updateStatus(id: UUID, tenantId: UUID, status: String): Alert?

    suspend fun delete(id: UUID, tenantId: UUID): Boolean
}

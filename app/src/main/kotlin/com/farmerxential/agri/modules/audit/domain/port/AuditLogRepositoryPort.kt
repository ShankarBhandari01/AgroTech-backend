package com.farmerxential.agri.modules.audit.domain.port

import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface AuditLogRepositoryPort {
    fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): Flow<UserActivityLog>
    suspend fun save(log: UserActivityLog): UserActivityLog
    fun findAllFiltered(userId: String?, actionType: String?, entityType: String?, limit: Int, offset: Int): Flow<UserActivityLog>
    suspend fun countAllFiltered(userId: String?, actionType: String?, entityType: String?): Long
    fun findAllByUserIdOrderByCreatedAtDesc(userId: UUID, limit: Int): Flow<UserActivityLog>
    suspend fun deleteAllByTenantId(tenantId: UUID)
}

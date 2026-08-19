package com.farmerxential.agri.modules.audit.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.modules.audit.dto.response.AuditLogResponse
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface AuditLogService {
    suspend fun getLogsByTenant(tenantId: String): Flow<UserActivityLog>
    suspend fun recordLog(tenantId: String, request: CreateAuditLogRequest): UserActivityLog
    suspend fun getAuditLogs(page: Int, limit: Int, userId: String?, actionType: String?, entityType: String?): PagedResponse<AuditLogResponse>
    suspend fun getUserActivity(userId: UUID, limit: Int): List<UserActivityLog>
}

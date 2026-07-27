package com.farmerxential.agri.modules.audit.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID

interface AuditLogService {
    suspend fun getLogsByTenant(tenantId: String): Flow<UserActivityLog>
    suspend fun recordLog(tenantId: String, request: CreateAuditLogRequest): UserActivityLog
    suspend fun getAuditLogs(page: Int, limit: Int, userId: String?, action: String?, resource: String?): PagedResponse<UserActivityLog>
    suspend fun getUserActivity(userId: UUID, limit: Int): List<UserActivityLog>
}

@Service
class AuditLogServiceImpl(
    private val repository: AuditLogRepositoryPort,
    private val tenantResolver: TenantResolver
) : AuditLogService {
    override suspend fun getLogsByTenant(tenantId: String): Flow<UserActivityLog> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyFlow()
        return repository.findAllByTenantIdOrderByCreatedAtDesc(tenantUuid)
    }

    override suspend fun recordLog(tenantId: String, request: CreateAuditLogRequest): UserActivityLog {
        return repository.save(
            UserActivityLog(
                tenantId = tenantResolver.resolve(tenantId),
                userId = request.userId,
                action = request.action,
                resource = request.resource,
                featureKey = request.featureKey,
                resourceId = request.resourceId,
                status = request.status,
                details = request.details,
                ipAddress = request.ipAddress
            )
        )
    }

    override suspend fun getAuditLogs(
        page: Int,
        limit: Int,
        userId: String?,
        action: String?,
        resource: String?
    ): PagedResponse<UserActivityLog> {
        val offset = (page - 1) * limit
        val logs = repository.findAllFiltered(userId, action, resource, limit, offset).toList()
        val total = repository.countAllFiltered(userId, action, resource)
        return PagedResponse(logs, page, limit, total)
    }

    override suspend fun getUserActivity(userId: UUID, limit: Int): List<UserActivityLog> {
        return repository.findAllByUserIdOrderByCreatedAtDesc(userId, limit).toList()
    }
}

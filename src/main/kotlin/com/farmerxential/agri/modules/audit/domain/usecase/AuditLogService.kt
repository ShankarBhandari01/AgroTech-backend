package com.farmerxential.agri.modules.audit.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.modules.audit.dto.response.AuditLogActor
import com.farmerxential.agri.modules.audit.dto.response.AuditLogResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID

interface AuditLogService {
    suspend fun getLogsByTenant(tenantId: String): Flow<UserActivityLog>
    suspend fun recordLog(tenantId: String, request: CreateAuditLogRequest): UserActivityLog
    suspend fun getAuditLogs(page: Int, limit: Int, userId: String?, action: String?, resource: String?): PagedResponse<AuditLogResponse>
    suspend fun getUserActivity(userId: UUID, limit: Int): List<UserActivityLog>
}

@Service
class AuditLogServiceImpl(
    private val repository: AuditLogRepositoryPort,
    private val userRepository: com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort,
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
    ): PagedResponse<AuditLogResponse> {
        val offset = (page - 1) * limit
        val logs = repository.findAllFiltered(userId, action, resource, limit, offset).toList()
        val total = repository.countAllFiltered(userId, action, resource)

        // One batched lookup for the whole page, not a findById per row.
        val actorIds = logs.mapNotNull { it.userId }.distinct()
        val actors = if (actorIds.isEmpty()) emptyMap() else {
            userRepository.findAllById(actorIds).toList().associate { user ->
                user.id!! to AuditLogActor(user.id, user.firstName, user.lastName, user.email)
            }
        }

        return PagedResponse(
            logs.map { AuditLogResponse.from(it, it.userId?.let { id -> actors[id] }) },
            page,
            limit,
            total
        )
    }

    override suspend fun getUserActivity(userId: UUID, limit: Int): List<UserActivityLog> {
        return repository.findAllByUserIdOrderByCreatedAtDesc(userId, limit).toList()
    }
}

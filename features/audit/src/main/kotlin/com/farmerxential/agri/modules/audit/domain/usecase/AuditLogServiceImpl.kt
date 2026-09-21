package com.farmerxential.agri.modules.audit.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.tenant.TenantDirectory
import com.farmerxential.agri.core.security.TenantContext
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

@Service
class AuditLogServiceImpl(
    private val repository: AuditLogRepositoryPort,
    private val userDirectory: UserDirectory,
    private val tenantResolver: TenantResolver,
    private val tenantDirectory: TenantDirectory,
) : AuditLogService {
    override suspend fun getLogsByTenant(tenantId: String): Flow<UserActivityLog> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyFlow()
        return repository.findAllByTenantIdOrderByCreatedAtDesc(tenantUuid)
    }

    /**
     * An audit row must belong to a tenant.
     *
     * It used to store whatever `tenantResolver.resolve` returned, including null when the caller
     * passed a slug that resolved to nothing — 15 such rows exist, all from before auth/login was
     * moved out of AuditLogWebFilter. A row attributed to nobody cannot be read by the organisation
     * whose action it records, so it is not an audit trail; it is storage.
     *
     * Refusing is safe because every caller that audits as a side-effect already treats a failure as
     * best-effort and logs it. The one caller that surfaces this — the audit API — should fail on an
     * unknown tenant.
     *
     * The write also runs as the tenant it is writing. On an unauthenticated request the connection
     * carries no tenant, so without this the insert would be refused by the table's own policy and
     * the row would be lost rather than misattributed.
     */
    override suspend fun recordLog(tenantId: String, request: CreateAuditLogRequest): UserActivityLog {
        val resolved = tenantResolver.resolve(tenantId)
            ?: throw IllegalArgumentException("Cannot record an audit entry for unknown tenant '$tenantId'")

        return TenantContext.withTenant(resolved.toString()) { save(resolved, request) }
    }

    private suspend fun save(tenantId: UUID, request: CreateAuditLogRequest): UserActivityLog {
        return repository.save(
            UserActivityLog(
                tenantId = tenantId,
                userId = request.userId,
                action = request.action,
                resource = request.resource,
                featureKey = request.featureKey,
                resourceId = request.resourceId,
                status = request.status,
                details = request.details,
                ipAddress = request.ipAddress,
                userAgent = request.userAgent,
                actionType = request.actionType,
                entityType = request.entityType,
                entityLabel = request.entityLabel,
                changes = request.changes,
                deviceType = request.deviceType,
                osName = request.osName,
                browserName = request.browserName,
                geoCountry = request.geoCountry,
                geoRegion = request.geoRegion,
                geoCity = request.geoCity
            )
        )
    }

    override suspend fun getAuditLogs(
        page: Int,
        limit: Int,
        userId: String?,
        actionType: String?,
        entityType: String?
    ): PagedResponse<AuditLogResponse> {
        val offset = (page - 1) * limit
        val logs = repository.findAllFiltered(userId, actionType, entityType, limit, offset).toList()
        val total = repository.countAllFiltered(userId, actionType, entityType)

        // One batched lookup for the whole page, not a findById per row.
        val actorIds = logs.mapNotNull { it.userId }.distinct()
        val actors = if (actorIds.isEmpty()) emptyMap() else {
            userDirectory.findAllById(actorIds).associate { user ->
                user.id to AuditLogActor(user.id, user.firstName, user.lastName, user.email)
            }
        }

        return PagedResponse(
            logs.map { AuditLogResponse.from(it, it.userId?.let { id -> actors[id] }) },
            page,
            limit,
            total
        )
    }

    override suspend fun getPlatformAuditLogs(
        page: Int,
        limit: Int,
        userId: String?,
        actionType: String?,
        entityType: String?,
    ): PagedResponse<AuditLogResponse> {
        val offset = (page - 1) * limit
        val logs = repository.findAllFilteredAcrossTenants(userId, actionType, entityType, limit, offset)
        val total = repository.countAllFilteredAcrossTenants(userId, actionType, entityType)

        // Actors resolve across organisations without any special handling: `users` is not under
        // row-level security, so one batched lookup covers a page drawn from several tenants.
        val actorIds = logs.mapNotNull { it.userId }.distinct()
        val actors = if (actorIds.isEmpty()) emptyMap() else {
            userDirectory.findAllById(actorIds).associate { user ->
                user.id to AuditLogActor(user.id, user.firstName, user.lastName, user.email)
            }
        }

        // ponytail: one lookup per distinct organisation on the page, not one batched call — a page
        // spans a handful of tenants at most. Add a findAllById to TenantDirectory if a page ever
        // spans enough of them to notice.
        val tenantNames = logs.mapNotNull { it.tenantId }.distinct().associateWith { id ->
            tenantDirectory.findTenant(id)?.let { it.name ?: it.code }
        }

        return PagedResponse(
            logs.map { log ->
                AuditLogResponse
                    .from(log, log.userId?.let { id -> actors[id] })
                    .copy(tenantName = log.tenantId?.let { tenantNames[it] })
            },
            page,
            limit,
            total
        )
    }

    override suspend fun getUserActivity(userId: UUID, limit: Int): List<UserActivityLog> {
        return repository.findAllByUserIdOrderByCreatedAtDesc(userId, limit).toList()
    }
}

package com.farmerxential.agri.modules.audit.data.repository

import com.farmerxential.agri.modules.audit.data.entity.UserActivityLogEntity
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import com.farmerxential.agri.core.security.TenantContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class AuditLogRepositoryAdapter(
    private val repository: AuditLogR2dbcRepository
) : AuditLogRepositoryPort {

    override fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): Flow<UserActivityLog> =
        repository.findAllByTenantIdOrderByCreatedAtDesc(tenantId).map { it.toDomain() }

    override suspend fun save(log: UserActivityLog): UserActivityLog = repository.save(log.toEntity()).toDomain()

    override fun findAllFiltered(userId: String?, actionType: String?, entityType: String?, limit: Int, offset: Int): Flow<UserActivityLog> =
        repository.findAllFiltered(userId, actionType, entityType, limit, offset).map { it.toDomain() }

    override suspend fun countAllFiltered(userId: String?, actionType: String?, entityType: String?): Long =
        repository.countAllFiltered(userId, actionType, entityType)

    override fun findAllByUserIdOrderByCreatedAtDesc(userId: UUID, limit: Int): Flow<UserActivityLog> =
        repository.findAllByUserIdOrderByCreatedAtDesc(userId, limit).map { it.toDomain() }

    override suspend fun deleteAllByTenantId(tenantId: UUID) = repository.deleteAllByTenantId(tenantId)

    // The estate-wide reads. Note there is no second query: the filtered SQL above carries no tenant
    // predicate at all — row-level security is the only thing scoping it — so running the very same
    // statement with isolation lifted is what makes it estate-wide. That is also why this must stay
    // the narrowest possible span: everything inside sees every organisation's rows.
    override suspend fun findAllFilteredAcrossTenants(
        userId: String?,
        actionType: String?,
        entityType: String?,
        limit: Int,
        offset: Int,
    ): List<UserActivityLog> = TenantContext.withPlatformScope {
        repository.findAllFiltered(userId, actionType, entityType, limit, offset).map { it.toDomain() }.toList()
    }

    override suspend fun countAllFilteredAcrossTenants(userId: String?, actionType: String?, entityType: String?): Long =
        TenantContext.withPlatformScope { repository.countAllFiltered(userId, actionType, entityType) }

    private fun UserActivityLogEntity.toDomain() = UserActivityLog(
        id = id, userId = userId, tenantId = tenantId, action = action, resource = resource,
        featureKey = featureKey, resourceId = resourceId, details = details?.asString(), status = status,
        ipAddress = ipAddress, userAgent = userAgent,
        actionType = actionType, entityType = entityType, entityLabel = entityLabel,
        changes = changes?.asString(), deviceType = deviceType, osName = osName, browserName = browserName,
        geoCountry = geoCountry, geoRegion = geoRegion, geoCity = geoCity,
        createdAt = createdAt
    )

    private fun UserActivityLog.toEntity() = UserActivityLogEntity(
        id = id, userId = userId, tenantId = tenantId, action = action, resource = resource,
        featureKey = featureKey, resourceId = resourceId, details = details?.let { Json.of(it) }, status = status,
        ipAddress = ipAddress, userAgent = userAgent,
        actionType = actionType, entityType = entityType, entityLabel = entityLabel,
        changes = changes?.let { Json.of(it) }, deviceType = deviceType, osName = osName, browserName = browserName,
        geoCountry = geoCountry, geoRegion = geoRegion, geoCity = geoCity,
        createdAt = createdAt
    )
}

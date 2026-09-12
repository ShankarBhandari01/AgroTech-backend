package com.farmerxential.agri.modules.audit.dto.response

import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import java.time.OffsetDateTime
import java.util.UUID

data class AuditLogResponse(
    val id: UUID?,
    val userId: UUID?,
    val user: AuditLogActor?,
    val tenantId: UUID?,
    /**
     * The organisation this happened in. Filled only on the estate-wide read, where rows from
     * different organisations sit in one list and an id alone would leave every line ambiguous.
     * Null on the tenant-scoped read, where every row is necessarily the caller's own.
     */
    val tenantName: String? = null,
    val action: String,
    val resource: String,
    val featureKey: String?,
    val resourceId: String?,
    val details: String?,
    val status: String,
    val ipAddress: String?,
    val userAgent: String?,
    val actionType: String?,
    val entityType: String?,
    val entityLabel: String?,
    val changes: String?,
    val deviceType: String?,
    val osName: String?,
    val browserName: String?,
    val geoCountry: String?,
    val geoRegion: String?,
    val geoCity: String?,
    val createdAt: OffsetDateTime
) {
    companion object {
        fun from(log: UserActivityLog, actor: AuditLogActor?) = AuditLogResponse(
            id = log.id,
            userId = log.userId,
            user = actor,
            tenantId = log.tenantId,
            action = log.action,
            resource = log.resource,
            featureKey = log.featureKey,
            resourceId = log.resourceId,
            details = log.details,
            status = log.status,
            ipAddress = log.ipAddress,
            userAgent = log.userAgent,
            actionType = log.actionType,
            entityType = log.entityType,
            entityLabel = log.entityLabel,
            changes = log.changes,
            deviceType = log.deviceType,
            osName = log.osName,
            browserName = log.browserName,
            geoCountry = log.geoCountry,
            geoRegion = log.geoRegion,
            geoCity = log.geoCity,
            createdAt = log.createdAt
        )
    }
}

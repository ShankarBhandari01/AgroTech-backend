package com.farmerxential.agri.modules.audit.dto.response

import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The actor behind a log row. The audit table stores only a user_id, so without this the admin
 * panel had nothing but a UUID to render and every row showed "System / Guest" — including the
 * correctly attributed ones. Null when the action genuinely had no authenticated actor (a failed
 * login with an unknown email, say), which is what "System / Guest" is actually for.
 */
data class AuditLogActor(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?
)

data class AuditLogResponse(
    val id: UUID?,
    val userId: UUID?,
    val user: AuditLogActor?,
    val tenantId: UUID?,
    val action: String,
    val resource: String,
    val featureKey: String?,
    val resourceId: String?,
    val details: String?,
    val status: String,
    val ipAddress: String?,
    val userAgent: String?,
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
            createdAt = log.createdAt
        )
    }
}

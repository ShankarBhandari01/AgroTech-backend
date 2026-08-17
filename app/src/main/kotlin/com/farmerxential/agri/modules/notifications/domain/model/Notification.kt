package com.farmerxential.agri.modules.notifications.domain.model

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.time.OffsetDateTime
import java.util.UUID

data class Notification(
    val id: UUID? = null,
    val tenantId: UUID,
    val userId: UUID,
    val eventType: String,
    val severity: InboxSeverity,
    val title: String,
    val body: String,
    val link: String? = null,
    /** Raw JSON, kept as a string so the domain never names the driver's Json type. */
    val payload: String? = null,
    val readAt: OffsetDateTime? = null,
    val createdAt: OffsetDateTime = OffsetDateTime.now(),
    val dedupeKey: String
)

package com.farmerxential.agri.modules.notifications.dto.response

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import java.time.OffsetDateTime
import java.util.UUID

/**
 * `tenantId` and `userId` are dropped: the caller's token decided both, so echoing them back says
 * nothing and widens what a leaked response reveals.
 */
data class NotificationResponse(
    val id: UUID?,
    val eventType: String,
    val severity: InboxSeverity,
    val title: String,
    val body: String,
    val link: String?,
    val read: Boolean,
    val readAt: OffsetDateTime?,
    val createdAt: OffsetDateTime
) {
    companion object {
        fun from(n: Notification) = NotificationResponse(
            id = n.id,
            eventType = n.eventType,
            severity = n.severity,
            title = n.title,
            body = n.body,
            link = n.link,
            // A derived boolean as well as the timestamp: the bell menu only ever asks "is this
            // unread", and `readAt != null` at three call sites is where inconsistencies start.
            read = n.readAt != null,
            readAt = n.readAt,
            createdAt = n.createdAt
        )
    }
}

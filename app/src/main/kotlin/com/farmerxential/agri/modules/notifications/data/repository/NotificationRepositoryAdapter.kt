package com.farmerxential.agri.modules.notifications.data.repository

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.data.entity.NotificationEntity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

@Component
class NotificationRepositoryAdapter(
    private val repository: NotificationR2dbcRepository
) : NotificationRepositoryPort {

    override suspend fun insertIfAbsent(notification: Notification): Boolean =
        repository.insertIfAbsent(
            id = notification.id ?: UUID.randomUUID(),
            tenantId = notification.tenantId,
            userId = notification.userId,
            eventType = notification.eventType,
            severity = notification.severity.wire,
            title = notification.title,
            body = notification.body,
            link = notification.link,
            payload = notification.payload?.let { Json.of(it) },
            createdAt = notification.createdAt,
            dedupeKey = notification.dedupeKey
        ) > 0

    override fun findPage(userId: UUID, unreadOnly: Boolean, limit: Int, offset: Int): Flow<Notification> =
        (if (unreadOnly) repository.findUnreadPage(userId, limit, offset)
         else repository.findPage(userId, limit, offset)).map { it.toDomain() }

    override suspend fun count(userId: UUID, unreadOnly: Boolean): Long =
        if (unreadOnly) repository.countUnread(userId) else repository.countAll(userId)

    override suspend fun markRead(id: UUID, userId: UUID): Notification? {
        // Re-read rather than trusting the update count: marking an already-read notification is
        // idempotent, so 0 rows updated still means "here is your notification", not "not found".
        repository.markRead(id, userId)
        return repository.findByIdAndUserId(id, userId)?.toDomain()
    }

    override suspend fun markAllRead(userId: UUID): Long = repository.markAllRead(userId)

    override suspend fun delete(id: UUID, userId: UUID): Boolean = repository.deleteOwned(id, userId) > 0

    override suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long = repository.purgeOlderThan(cutoff)

    private fun NotificationEntity.toDomain() = Notification(
        id = id, tenantId = tenantId, userId = userId, eventType = eventType,
        severity = InboxSeverity.fromWire(severity) ?: InboxSeverity.INFO,
        title = title, body = body, link = link, payload = payload?.asString(),
        readAt = readAt, createdAt = createdAt, dedupeKey = dedupeKey
    )
}

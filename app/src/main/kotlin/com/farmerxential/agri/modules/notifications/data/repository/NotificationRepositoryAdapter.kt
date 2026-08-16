package com.farmerxential.agri.modules.notifications.data.repository

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.data.entity.NotificationEntity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import io.r2dbc.postgresql.codec.Json
import io.r2dbc.spi.Readable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

@Component
class NotificationRepositoryAdapter(
    private val repository: NotificationR2dbcRepository,
    private val client: DatabaseClient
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

    override fun findPage(userId: UUID, unreadOnly: Boolean, limit: Int, offset: Int): Flow<Notification> {
        val sql = """
            SELECT * FROM notifications
             WHERE user_id = :userId ${if (unreadOnly) "AND read_at IS NULL" else ""}
             -- id breaks ties so the same page is the same page on every request.
             ORDER BY created_at DESC, id
             LIMIT :limit OFFSET :offset
        """.trimIndent()
        return client.sql(sql)
            .bind("userId", userId)
            .bind("limit", limit)
            .bind("offset", offset)
            .map { row: Readable -> row.toNotification() }
            .all()
            .asFlow()
    }

    override suspend fun count(userId: UUID, unreadOnly: Boolean): Long {
        val sql = "SELECT COUNT(*) AS total FROM notifications WHERE user_id = :userId" +
            if (unreadOnly) " AND read_at IS NULL" else ""
        return client.sql(sql)
            .bind("userId", userId)
            .map { row -> (row.get("total") as Number).toLong() }
            .one()
            .awaitSingle()
    }

    override suspend fun markRead(id: UUID, userId: UUID): Notification? {
        // Re-read rather than trusting the update count: marking an already-read notification is
        // idempotent, so 0 rows updated still means "here is your notification", not "not found".
        repository.markRead(id, userId)
        return repository.findByIdAndUserId(id, userId)?.toDomain()
    }

    override suspend fun markAllRead(userId: UUID): Long = repository.markAllRead(userId)

    override suspend fun delete(id: UUID, userId: UUID): Boolean = repository.deleteOwned(id, userId) > 0

    override suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long = repository.purgeOlderThan(cutoff)

    private fun Readable.toNotification() = Notification(
        id = get("id", UUID::class.java),
        tenantId = get("tenant_id", UUID::class.java)!!,
        userId = get("user_id", UUID::class.java)!!,
        eventType = get("event_type", String::class.java) ?: "",
        severity = InboxSeverity.fromWire(get("severity", String::class.java)) ?: InboxSeverity.INFO,
        title = get("title", String::class.java) ?: "",
        body = get("body", String::class.java) ?: "",
        link = get("link", String::class.java),
        payload = get("payload", Json::class.java)?.asString(),
        readAt = get("read_at", OffsetDateTime::class.java),
        createdAt = get("created_at", OffsetDateTime::class.java) ?: OffsetDateTime.now(),
        dedupeKey = get("dedupe_key", String::class.java) ?: ""
    )

    private fun NotificationEntity.toDomain() = Notification(
        id = id, tenantId = tenantId, userId = userId, eventType = eventType,
        severity = InboxSeverity.fromWire(severity) ?: InboxSeverity.INFO,
        title = title, body = body, link = link, payload = payload?.asString(),
        readAt = readAt, createdAt = createdAt, dedupeKey = dedupeKey
    )
}

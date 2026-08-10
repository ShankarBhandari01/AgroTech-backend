package com.farmerxential.agri.infra.notifications.outbox

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

/**
 * One notification, one channel, one row.
 *
 * Read-only as far as Spring Data is concerned: every write goes through an explicit statement on
 * the repository. That is not incidental — the insert needs `ON CONFLICT DO NOTHING` for
 * idempotency and the state transitions need to be conditional (`WHERE status = 'PENDING'`) to be
 * safe against the sweeper. `save()` can express neither, so it is never used, and the entity does
 * not implement Persistable to pretend otherwise.
 */
@Table("notification_outbox")
data class NotificationOutboxEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column("tenant_id") val tenantId: UUID,
    @Column("user_id") val userId: UUID? = null,
    @Column("event_type") val eventType: String,
    @Column("channel") val channel: String,

    @Column("destination") val destination: String? = null,
    @Column("subject") val subject: String? = null,
    @Column("from_name") val fromName: String? = null,
    @Column("reply_to") val replyTo: String? = null,
    @Column("body") val body: String,
    @Column("payload") val payload: Json? = null,

    @Column("status") val status: String = "PENDING",
    @Column("attempts") val attempts: Short = 0,
    @Column("next_attempt_at") val nextAttemptAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("last_error") val lastError: String? = null,
    @Column("provider_message_id") val providerMessageId: String? = null,

    @Column("dedupe_key") val dedupeKey: String,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("updated_at") val updatedAt: OffsetDateTime = OffsetDateTime.now()
)

/** Terminal and non-terminal states, kept out of string literals scattered through the code. */
object OutboxStatus {
    const val PENDING = "PENDING"
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val FAILED = "FAILED"
}

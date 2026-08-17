package com.farmerxential.agri.infra.notifications.outbox

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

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

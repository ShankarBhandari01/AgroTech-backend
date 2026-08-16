package com.farmerxential.agri.modules.notifications.data.entity

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

@Table("notifications")
data class NotificationEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column("tenant_id") val tenantId: UUID,
    @Column("user_id") val userId: UUID,
    @Column("event_type") val eventType: String,
    @Column("severity") val severity: String,
    @Column("title") val title: String,
    @Column("body") val body: String,
    @Column("link") val link: String? = null,
    // Json, not String: R2dbcCustomConversionsConfig documents at length why a global
    // String->Json converter breaks every other query in the app.
    @Column("payload") val payload: Json? = null,
    @Column("read_at") val readAt: OffsetDateTime? = null,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("dedupe_key") val dedupeKey: String
)

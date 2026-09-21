package com.farmerxential.agri.modules.users.drafts.data.entity

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

@Table("registration_drafts")
data class RegistrationDraftEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column("tenant_id") val tenantId: UUID,
    @Column("created_by") val createdBy: UUID,
    // Json, not String: R2dbcCustomConversionsConfig documents at length why a global
    // String->Json converter breaks every other query in the app.
    @Column("payload") val payload: Json,
    @Column("current_step") val currentStep: Int = 0,
    @Column("version") val version: Int = 1,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("updated_at") val updatedAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("expires_at") val expiresAt: OffsetDateTime
)

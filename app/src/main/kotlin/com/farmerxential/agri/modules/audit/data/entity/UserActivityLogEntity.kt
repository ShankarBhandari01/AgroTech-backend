package com.farmerxential.agri.modules.audit.data.entity

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

/** created_at is timestamptz here (unlike most other tables' LocalDateTime columns). */
@Table("user_activity_logs")
data class UserActivityLogEntity(
    @Id
    val id: UUID? = null,

    @Column("user_id")
    val userId: UUID? = null,

    @Column("tenant_id")
    val tenantId: UUID? = null,

    @Column("action")
    val action: String,

    @Column("resource")
    val resource: String,

    @Column("feature_key")
    val featureKey: String? = null,

    @Column("resource_id")
    val resourceId: String? = null,

    @Column("details")
    val details: Json? = null,

    @Column("status")
    val status: String = "SUCCESS",

    @Column("ip_address")
    val ipAddress: String? = null,

    @Column("user_agent")
    val userAgent: String? = null,

    @Column("created_at")
    val createdAt: OffsetDateTime = OffsetDateTime.now()
)

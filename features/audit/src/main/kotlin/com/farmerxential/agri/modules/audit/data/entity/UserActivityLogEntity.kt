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

    // Enrichment (V42). Every one defaults to null: nothing writes them yet, so existing
    // construction sites are untouched, and the rows already in the table have no values to give.
    @Column("action_type")
    val actionType: String? = null,

    @Column("entity_type")
    val entityType: String? = null,

    /** The affected record's name as it was at the time — denormalised so the row survives a delete. */
    @Column("entity_label")
    val entityLabel: String? = null,

    @Column("changes")
    val changes: Json? = null,

    @Column("geo_country")
    val geoCountry: String? = null,

    @Column("geo_region")
    val geoRegion: String? = null,

    @Column("geo_city")
    val geoCity: String? = null,

    @Column("device_type")
    val deviceType: String? = null,

    @Column("os_name")
    val osName: String? = null,

    @Column("browser_name")
    val browserName: String? = null,

    @Column("created_at")
    val createdAt: OffsetDateTime = OffsetDateTime.now()
)

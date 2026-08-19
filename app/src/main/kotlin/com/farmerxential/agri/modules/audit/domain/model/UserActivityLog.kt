package com.farmerxential.agri.modules.audit.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * [details] and [changes] are raw JSON payload text — the R2DBC-specific
 * [io.r2dbc.postgresql.codec.Json] wrapper stays in the data layer.
 */
data class UserActivityLog(
    val id: UUID? = null,
    val userId: UUID? = null,
    val tenantId: UUID? = null,
    val action: String,
    val resource: String,
    val featureKey: String? = null,
    val resourceId: String? = null,
    val details: String? = null,
    val status: String = "SUCCESS",
    val ipAddress: String? = null,
    val userAgent: String? = null,
    val actionType: String? = null,
    val entityType: String? = null,
    val entityLabel: String? = null,
    val changes: String? = null,
    val deviceType: String? = null,
    val osName: String? = null,
    val browserName: String? = null,
    val geoCountry: String? = null,
    val geoRegion: String? = null,
    val geoCity: String? = null,
    val createdAt: OffsetDateTime = OffsetDateTime.now()
)

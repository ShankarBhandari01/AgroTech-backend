package com.farmerxential.agri.modules.field.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import java.time.OffsetDateTime

/**
 * One GPS fix. [recordedAt] is the DEVICE clock, not arrival time — a phone syncing a buffered
 * queue after hours without signal must land its points where they were taken.
 */
data class LocationFix(
    @field:DecimalMin("-90.0") @field:DecimalMax("90.0")
    val latitude: Double,

    @field:DecimalMin("-180.0") @field:DecimalMax("180.0")
    val longitude: Double,

    val accuracyM: Float? = null,
    val speedMps: Float? = null,
    val headingDeg: Float? = null,
    val batteryPct: Short? = null,
    val recordedAt: OffsetDateTime
)

/**
 * Batch upload. Capped because a device returning from a long offline stretch would otherwise
 * post its entire queue in one request — the cap makes it paginate instead of timing out, and
 * bounds the multi-row INSERT.
 */
data class LocationBatchRequest(
    @field:NotEmpty(message = "At least one fix is required")
    @field:Size(max = 500, message = "At most 500 fixes per batch")
    @field:Valid
    val batch: List<LocationFix>
)

data class ShiftResponse(
    val id: String,
    val startedAt: String,
    val endedAt: String?,
    val pointCount: Int,
    val open: Boolean
)

data class LivePosition(
    val userId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val batteryPct: Short?,
    val recordedAt: String
)

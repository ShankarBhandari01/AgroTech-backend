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

/**
 * One row of the admin shift-management screen. [autoClosed] is surfaced deliberately: a shift the
 * system closed on timeout is not the same as one the worker ended, and hiding the difference would
 * let a dead battery read as a completed day.
 */
data class ShiftSummary(
    val shiftId: String,
    val startedAt: String,
    val endedAt: String?,
    val open: Boolean,
    val durationMinutes: Long,
    val pointCount: Int,
    val autoClosed: Boolean,
    /** Where the shift finished — the last fix recorded against it, if any. */
    val lastLatitude: Double?,
    val lastLongitude: Double?
)

/**
 * One worker and their shifts in the selected window. The page is over WORKERS, so these totals
 * are complete for the window rather than "whatever happened to fall on this page" — which is the
 * only way a performance figure means anything.
 */
data class WorkerShiftGroup(
    val userId: String,
    val name: String,
    val email: String?,
    val shiftCount: Int,
    val totalMinutes: Long,
    val totalPoints: Int,
    val onShiftNow: Boolean,
    /** Shifts the system closed on timeout — a dead battery, not a completed day. */
    val autoClosedCount: Int,
    val lastStartedAt: String,
    val shifts: List<ShiftSummary>
)

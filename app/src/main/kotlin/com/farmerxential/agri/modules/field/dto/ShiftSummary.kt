package com.farmerxential.agri.modules.field.dto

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

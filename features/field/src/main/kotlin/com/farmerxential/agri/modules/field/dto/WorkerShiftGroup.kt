package com.farmerxential.agri.modules.field.dto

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

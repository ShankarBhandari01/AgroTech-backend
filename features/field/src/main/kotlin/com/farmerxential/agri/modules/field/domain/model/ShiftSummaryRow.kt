package com.farmerxential.agri.modules.field.domain.model

import java.time.OffsetDateTime
import java.util.UUID

data class ShiftSummaryRow(
    val shiftId: UUID,
    val userId: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val startedAt: OffsetDateTime,
    val endedAt: OffsetDateTime?,
    val pointCount: Int,
    val autoClosed: Boolean,
    val lastLatitude: Double?,
    val lastLongitude: Double?
)

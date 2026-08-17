package com.farmerxential.agri.modules.field.domain.model

import java.time.OffsetDateTime
import java.util.UUID

data class LocationRow(
    val tenantId: UUID,
    val userId: UUID,
    val shiftId: UUID,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val speedMps: Float?,
    val headingDeg: Float?,
    val batteryPct: Short?,
    val recordedAt: OffsetDateTime
)

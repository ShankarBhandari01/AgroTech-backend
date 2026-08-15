package com.farmerxential.agri.modules.field.dto

import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import java.time.OffsetDateTime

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

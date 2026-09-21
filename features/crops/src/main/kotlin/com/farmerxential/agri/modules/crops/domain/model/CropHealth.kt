package com.farmerxential.agri.modules.crops.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class CropHealth(
    val id: UUID? = null,
    val regionId: UUID,
    val cropId: UUID,
    val ndviScore: Float,
    val pestPressure: Float,
    val diseaseIncidence: Float,
    val yieldForecastPct: Float,
    val stage: String,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)

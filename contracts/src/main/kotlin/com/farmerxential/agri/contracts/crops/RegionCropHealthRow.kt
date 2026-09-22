package com.farmerxential.agri.contracts.crops

import java.util.UUID

/** One region's crop-health reading, already joined to its region and crop names. */
data class RegionCropHealthRow(
    val regionId: UUID,
    val regionName: String,
    val crop: String,
    val stage: String,
    val ndviScore: Double,
    val pestPressure: Double,
    val diseaseIncidence: Double,
    val yieldForecastPct: Double,
)

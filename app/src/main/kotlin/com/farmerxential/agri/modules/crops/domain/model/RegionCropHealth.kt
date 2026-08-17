package com.farmerxential.agri.modules.crops.domain.model

import java.util.UUID

/**
 * Region-level crop-health view (crop_health joined to its region and crop). Distinct from
 * [CropHealth], which is the raw per-record model with only foreign keys — this carries the
 * resolved region/crop names the dashboard needs to render and match rows by region.
 */
data class RegionCropHealth(
    val regionId: UUID,
    val regionName: String,
    val crop: String,
    val stage: String,
    val ndviScore: Double,
    val pestPressure: Double,
    val diseaseIncidence: Double,
    val yieldForecastPct: Double
)

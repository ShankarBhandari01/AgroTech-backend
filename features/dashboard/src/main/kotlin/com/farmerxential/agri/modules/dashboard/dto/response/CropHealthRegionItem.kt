package com.farmerxential.agri.modules.dashboard.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

data class CropHealthRegionItem(
    @get:JsonProperty("region_id") val regionId: String,
    @get:JsonProperty("region_name") val regionName: String,
    @get:JsonProperty("crop") val crop: String,
    @get:JsonProperty("stage") val stage: String,
    @get:JsonProperty("ndvi_score") val ndviScore: Double,
    @get:JsonProperty("pest_pressure") val pestPressure: Double,
    @get:JsonProperty("disease_incidence") val diseaseIncidence: Double,
    @get:JsonProperty("yield_forecast_pct") val yieldForecastPct: Double
)

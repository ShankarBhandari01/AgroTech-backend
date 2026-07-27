package com.farmerxential.agri.modules.dashboard.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

/**
 * Per-region crop-health row for the dashboard's Spectral Vigor Matrix / map. Field names are
 * emitted as snake_case (via @JsonProperty) to match the frontend crop-health page and
 * NigeriaRiskMap, which read `region_id`/`ndvi_score`/… — the rest of the API is camelCase, so
 * these are pinned explicitly rather than relying on a global naming strategy.
 */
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

data class CropHealthMetrics(
    val overallStatus: String = "Good",
    val ndviScore: Double = 0.72,
    // No moisture column exists on crop_health (or anywhere else in agrotech) — kept as a
    // documented default rather than fabricating a mapping to an unrelated field.
    val moistureContentPercent: Double = 64.5,
    // Per-region breakdown the dashboard renders (empty when the tenant has no crop-health rows
    // yet). The three fields above remain the tenant-wide aggregate over this same list.
    val cropHealth: List<CropHealthRegionItem> = emptyList()
)

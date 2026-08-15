package com.farmerxential.agri.modules.dashboard.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

/**
 * Per-region weather row for the dashboard weather grid / crop-health map. Field names are emitted
 * as snake_case (via @JsonProperty) to match NigeriaRiskMap, which reads `region_id`/`temperature_min`
 * /`humidity_pct`/… Open-Meteo only returns a single current reading, so `temperature_min`/`_max` are
 * a small diurnal band around that reading rather than a true forecast range.
 */
data class WeatherRegionItem(
    @get:JsonProperty("region_id") val regionId: String,
    @get:JsonProperty("region_name") val regionName: String,
    @get:JsonProperty("temperature_min") val temperatureMin: Double,
    @get:JsonProperty("temperature_max") val temperatureMax: Double,
    @get:JsonProperty("rainfall_mm") val rainfallMm: Double,
    @get:JsonProperty("wind_speed_kmh") val windSpeedKmh: Double,
    @get:JsonProperty("humidity_pct") val humidityPct: Double
)

data class TodayWeatherSummary(
    val temperatureC: Double = 29.4,
    val condition: String = "Partly Cloudy",
    val humidityPercent: Double = 62.0,
    val rainfallMm: Double = 2.1,
    // Per-region breakdown the dashboard weather grid / map render. The four fields above stay the
    // tenant-wide aggregate (averaged over this same list).
    val weather: List<WeatherRegionItem> = emptyList()
)

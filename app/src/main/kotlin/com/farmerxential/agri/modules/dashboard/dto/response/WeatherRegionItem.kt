package com.farmerxential.agri.modules.dashboard.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

data class WeatherRegionItem(
    @get:JsonProperty("region_id") val regionId: String,
    @get:JsonProperty("region_name") val regionName: String,
    @get:JsonProperty("temperature_min") val temperatureMin: Double,
    @get:JsonProperty("temperature_max") val temperatureMax: Double,
    @get:JsonProperty("rainfall_mm") val rainfallMm: Double,
    @get:JsonProperty("wind_speed_kmh") val windSpeedKmh: Double,
    @get:JsonProperty("humidity_pct") val humidityPct: Double
)

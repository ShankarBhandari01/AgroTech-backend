package com.farmerxential.agri.modules.dashboard.dto.response

data class TodayWeatherSummary(
    val temperatureC: Double = 29.4,
    val condition: String = "Partly Cloudy",
    val humidityPercent: Double = 62.0,
    val rainfallMm: Double = 2.1,
    // Per-region breakdown the dashboard weather grid / map render. The four fields above stay the
    // tenant-wide aggregate (averaged over this same list).
    val weather: List<WeatherRegionItem> = emptyList()
)

package com.farmerxential.agri.modules.weather.dto.response

data class SoilTelemetryReport(
    val latitude: Double,
    val longitude: Double,
    val soilMoisturePercent: Double,
    val soilTemperatureC: Double,
    val soilType: String,
    val phLevel: Double,
    val NPKRatio: String
)

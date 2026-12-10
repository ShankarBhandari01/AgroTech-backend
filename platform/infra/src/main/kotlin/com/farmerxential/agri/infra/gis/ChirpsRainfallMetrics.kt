package com.farmerxential.agri.infra.gis

// 2. CHIRPS High-Resolution Daily Rainfall Telemetry
data class ChirpsRainfallMetrics(
    val latitude: Double,
    val longitude: Double,
    val dailyRainfallMm: Double? = null,
    val monthlyAccumulatedMm: Double? = null,
    val anomalyPercent: Double? = null
)

package com.farmerxential.agri.infra.gis

// 5. NASA POWER Solar Radiation & Agroclimatology
data class NasaPowerMetrics(
    val latitude: Double,
    val longitude: Double,
    val solarRadiationKwhM2: Double? = null,
    val relativeHumidity2m: Double? = null,
    val temperatureMaxC: Double? = null,
    val temperatureMinC: Double? = null
)

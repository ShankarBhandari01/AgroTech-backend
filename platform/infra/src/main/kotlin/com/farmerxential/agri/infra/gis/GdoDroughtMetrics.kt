package com.farmerxential.agri.infra.gis

// 4. GDO Global Drought Observatory Indicators
data class GdoDroughtMetrics(
    val latitude: Double,
    val longitude: Double,
    val droughtRiskIndex: Double? = null,
    val soilWaterDeficitIndex: Double? = null,
    val warningLevel: String? = null
)

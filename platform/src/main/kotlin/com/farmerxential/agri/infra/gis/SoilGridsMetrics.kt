package com.farmerxential.agri.infra.gis

// 3. ISRIC SoilGrids 250m Resolution Soil Properties
data class SoilGridsMetrics(
    val latitude: Double,
    val longitude: Double,
    val clayContentPercent: Double? = null,
    val sandContentPercent: Double? = null,
    val siltContentPercent: Double? = null,
    val organicCarbonGkg: Double? = null,
    val phWater: Double? = null,
    val nitrogenGkg: Double? = null
)

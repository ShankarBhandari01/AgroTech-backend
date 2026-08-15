package com.farmerxential.agri.infra.gis

data class Sentinel2SpectralMetrics(
    val latitude: Double,
    val longitude: Double,
    val ndvi: Double? = null,
    val evi: Double? = null,
    val ndwi: Double? = null,
    val cloudCoverPercent: Double? = null,
    val sensingDate: String? = null
)

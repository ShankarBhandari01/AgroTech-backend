package com.farmerxential.agri.infra.weather.dto

data class OpenMeteoSoilResponse(
    val latitude: Double,
    val longitude: Double,
    val current: OpenMeteoHourlyUnits? = null
)

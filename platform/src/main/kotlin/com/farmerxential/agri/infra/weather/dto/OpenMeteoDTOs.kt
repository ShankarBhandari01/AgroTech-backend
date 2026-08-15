package com.farmerxential.agri.infra.weather.dto

data class OpenMeteoSoilResponse(
    val latitude: Double,
    val longitude: Double,
    val current: OpenMeteoHourlyUnits? = null
)

data class OpenMeteoHourlyUnits(
    val temperature_2m: Double? = null,
    val relative_humidity_2m: Double? = null,
    val precipitation: Double? = null,
    val wind_speed_10m: Double? = null,
    val soil_temperature_0cm: Double? = null,
    val soil_moisture_0_to_1cm: Double? = null
)

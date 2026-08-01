package com.farmerxential.agri.modules.weather.domain.model

import java.io.Serializable
import java.time.LocalDateTime
import java.util.UUID

data class Weather(
    val id: UUID? = null,
    val latitude: Double,
    val longitude: Double,
    val temperatureC: Double,
    val humidityPercent: Double,
    val rainfallMm: Double,
    val windSpeedKmh: Double,
    val soilMoisturePercent: Double = 42.5,
    val soilTemperatureC: Double = 24.2,
    val soilType: String = "Loamy Clay",
    val phLevel: Double = 6.8,
    val nitrogenPpm: Double = 140.0,
    val phosphorusPpm: Double = 35.0,
    val potassiumPpm: Double = 180.0,
    val recordedAt: LocalDateTime = LocalDateTime.now()
) : Serializable

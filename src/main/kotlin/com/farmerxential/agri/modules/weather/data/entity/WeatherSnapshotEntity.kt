package com.farmerxential.agri.modules.weather.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("weather_snapshots")
data class WeatherSnapshotEntity(
    @Id
    val id: UUID? = null,

    @Column("latitude")
    val latitude: Double,

    @Column("longitude")
    val longitude: Double,

    @Column("temperature_c")
    val temperatureC: Double,

    @Column("humidity_percent")
    val humidityPercent: Double,

    @Column("rainfall_mm")
    val rainfallMm: Double,

    @Column("wind_speed_kmh")
    val windSpeedKmh: Double,

    // Soil Telemetry & Microclimate Attributes
    @Column("soil_moisture_percent")
    val soilMoisturePercent: Double = 42.5,

    @Column("soil_temperature_c")
    val soilTemperatureC: Double = 24.2,

    @Column("soil_type")
    val soilType: String = "Loamy Clay",

    @Column("ph_level")
    val phLevel: Double = 6.8,

    @Column("nitrogen_ppm")
    val nitrogenPpm: Double = 140.0,

    @Column("phosphorus_ppm")
    val phosphorusPpm: Double = 35.0,

    @Column("potassium_ppm")
    val potassiumPpm: Double = 180.0,

    @Column("recorded_at")
    val recordedAt: LocalDateTime = LocalDateTime.now()
)

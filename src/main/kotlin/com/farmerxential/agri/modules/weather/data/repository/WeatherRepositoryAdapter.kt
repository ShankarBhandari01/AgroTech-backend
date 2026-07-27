package com.farmerxential.agri.modules.weather.data.repository

import com.farmerxential.agri.modules.weather.data.entity.WeatherSnapshotEntity
import com.farmerxential.agri.modules.weather.domain.model.Weather
import com.farmerxential.agri.modules.weather.domain.port.WeatherRepositoryPort
import org.springframework.stereotype.Component

@Component
class WeatherRepositoryAdapter(
    private val repository: WeatherR2dbcRepository
) : WeatherRepositoryPort {

    override suspend fun findLatestByCoordinates(lat: Double, lon: Double): Weather? =
        repository.findLatestByCoordinates(lat, lon)?.toDomain()

    override suspend fun save(weather: Weather): Weather = repository.save(weather.toEntity()).toDomain()

    private fun WeatherSnapshotEntity.toDomain() = Weather(
        id = id, latitude = latitude, longitude = longitude, temperatureC = temperatureC,
        humidityPercent = humidityPercent, rainfallMm = rainfallMm, windSpeedKmh = windSpeedKmh,
        soilMoisturePercent = soilMoisturePercent, soilTemperatureC = soilTemperatureC, soilType = soilType,
        phLevel = phLevel, nitrogenPpm = nitrogenPpm, phosphorusPpm = phosphorusPpm, potassiumPpm = potassiumPpm,
        recordedAt = recordedAt
    )

    private fun Weather.toEntity() = WeatherSnapshotEntity(
        id = id, latitude = latitude, longitude = longitude, temperatureC = temperatureC,
        humidityPercent = humidityPercent, rainfallMm = rainfallMm, windSpeedKmh = windSpeedKmh,
        soilMoisturePercent = soilMoisturePercent, soilTemperatureC = soilTemperatureC, soilType = soilType,
        phLevel = phLevel, nitrogenPpm = nitrogenPpm, phosphorusPpm = phosphorusPpm, potassiumPpm = potassiumPpm,
        recordedAt = recordedAt
    )
}

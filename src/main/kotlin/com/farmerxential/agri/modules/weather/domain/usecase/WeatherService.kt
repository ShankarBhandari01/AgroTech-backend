package com.farmerxential.agri.modules.weather.domain.usecase

import com.farmerxential.agri.infra.weather.ExternalWeatherApiClient
import com.farmerxential.agri.modules.weather.domain.model.Weather
import com.farmerxential.agri.modules.weather.domain.port.WeatherRepositoryPort
import com.farmerxential.agri.modules.weather.dto.response.SoilTelemetryReport
import org.springframework.stereotype.Service

interface WeatherService {
    suspend fun getLatestWeather(lat: Double, lon: Double): Weather
    suspend fun getSoilTelemetry(lat: Double, lon: Double): SoilTelemetryReport
}

@Service
class WeatherServiceImpl(
    private val repository: WeatherRepositoryPort,
    private val externalWeatherApiClient: ExternalWeatherApiClient
) : WeatherService {
    override suspend fun getLatestWeather(lat: Double, lon: Double): Weather {
        val existing = repository.findLatestByCoordinates(lat, lon)
        if (existing != null) {
            return existing
        }

        // Dynamically fetch live telemetry from External Weather & Soil API
        val liveSnapshot = externalWeatherApiClient.fetchExternalSoilAndWeather(lat, lon)
        return repository.save(liveSnapshot)
    }

    override suspend fun getSoilTelemetry(lat: Double, lon: Double): SoilTelemetryReport {
        val snapshot = getLatestWeather(lat, lon)
        return SoilTelemetryReport(
            latitude = lat,
            longitude = lon,
            soilMoisturePercent = snapshot.soilMoisturePercent,
            soilTemperatureC = snapshot.soilTemperatureC,
            soilType = snapshot.soilType,
            phLevel = snapshot.phLevel,
            NPKRatio = "${snapshot.nitrogenPpm}:${snapshot.phosphorusPpm}:${snapshot.potassiumPpm}"
        )
    }
}

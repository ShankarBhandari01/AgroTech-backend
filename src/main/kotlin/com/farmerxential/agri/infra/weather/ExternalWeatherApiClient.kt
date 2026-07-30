package com.farmerxential.agri.infra.weather

import com.farmerxential.agri.modules.weather.domain.model.Weather

/**
 * Interface contract for external weather and soil telemetry API operations.
 */
interface ExternalWeatherApiClient {
    suspend fun fetchExternalSoilAndWeather(lat: Double, lon: Double): Weather
}

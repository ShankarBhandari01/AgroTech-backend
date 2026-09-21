package com.farmerxential.agri.modules.weather.domain.usecase

import com.farmerxential.agri.contracts.weather.Weather
import com.farmerxential.agri.modules.weather.dto.response.SoilTelemetryReport

interface WeatherService {
    suspend fun getLatestWeather(lat: Double, lon: Double): Weather
    suspend fun getSoilTelemetry(lat: Double, lon: Double): SoilTelemetryReport
}

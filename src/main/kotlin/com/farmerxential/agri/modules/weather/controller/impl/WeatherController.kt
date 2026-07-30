package com.farmerxential.agri.modules.weather.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.weather.controller.WeatherApi
import com.farmerxential.agri.modules.weather.domain.model.Weather
import com.farmerxential.agri.modules.weather.domain.usecase.WeatherService
import com.farmerxential.agri.modules.weather.dto.response.SoilTelemetryReport
import org.springframework.web.bind.annotation.*

@RestController
class WeatherController(
    private val service: WeatherService
) : WeatherApi {

    override suspend fun getCurrentWeather(
        @RequestParam lat: Double,
        @RequestParam lon: Double
    ): ApiResponse<Weather> {
        val snapshot = service.getLatestWeather(lat, lon)
        return ApiResponse(
            success = true,
            message = "Weather snapshot retrieved",
            data = snapshot
        )
    }

    override suspend fun getSoilTelemetry(
        @RequestParam lat: Double,
        @RequestParam lon: Double
    ): ApiResponse<SoilTelemetryReport> {
        val soil = service.getSoilTelemetry(lat, lon)
        return ApiResponse(
            success = true,
            message = "Soil telemetry report retrieved",
            data = soil
        )
    }
}

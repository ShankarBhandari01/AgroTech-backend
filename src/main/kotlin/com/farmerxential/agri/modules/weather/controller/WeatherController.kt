package com.farmerxential.agri.modules.weather.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.weather.domain.model.Weather
import com.farmerxential.agri.modules.weather.dto.response.SoilTelemetryReport
import com.farmerxential.agri.modules.weather.domain.usecase.WeatherService
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/weather")
class WeatherController(
    private val service: WeatherService
) {

    @GetMapping("/current")
    suspend fun getCurrentWeather(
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

    @GetMapping("/soil")
    suspend fun getSoilTelemetry(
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

package com.farmerxential.agri.modules.weather.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.weather.domain.model.Weather
import com.farmerxential.agri.modules.weather.dto.response.SoilTelemetryReport
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam

@Tag(name = "Weather & Soil Telemetry", description = "Live weather forecasts, temperature, precipitation, and remote sensed soil moisture telemetry")
@RequestMapping("/weather")
interface WeatherApi {

    @Operation(summary = "Get current live weather snapshot for coordinates")
    @GetMapping("/current")
    suspend fun getCurrentWeather(
        @RequestParam lat: Double,
        @RequestParam lon: Double
    ): ApiResponse<Weather>

    @Operation(summary = "Get soil moisture, temperature, and type telemetry")
    @GetMapping("/soil")
    suspend fun getSoilTelemetry(
        @RequestParam lat: Double,
        @RequestParam lon: Double
    ): ApiResponse<SoilTelemetryReport>
}

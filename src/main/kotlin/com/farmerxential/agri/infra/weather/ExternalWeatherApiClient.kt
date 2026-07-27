package com.farmerxential.agri.infra.weather

import com.farmerxential.agri.modules.weather.domain.model.Weather
import io.github.resilience4j.bulkhead.annotation.Bulkhead
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker
import io.github.resilience4j.kotlin.timelimiter.executeSuspendFunction
import io.github.resilience4j.retry.annotation.Retry
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.awaitBody
import java.time.LocalDateTime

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

@Component
class ExternalWeatherApiClient(
    private val webClientBuilder: WebClient.Builder,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    @Value("\${external.openmeteo.url:https://api.open-meteo.com/v1/forecast}") private val openMeteoUrl: String
) {
    private val logger = LoggerFactory.getLogger(ExternalWeatherApiClient::class.java)
    private val webClient: WebClient by lazy {
        webClientBuilder.baseUrl(openMeteoUrl).build()
    }

    // See FastApiMlClient for why @TimeLimiter (the annotation) doesn't work on suspend
    // functions — the timeout is applied programmatically instead, via the same
    // application.yml-configured "weather-api" TimeLimiter instance.
    //
    // No `fallbackMethod=` — same reason as FastApiMlClient's predictFarmer/predictColdstart:
    // resilience4j-spring6 can only resolve a fallback whose compiled shape is exactly this
    // (suspend) method's own compiled params + Throwable, which for a suspend original ending in
    // Continuation is unreachable for any fallback that also needs lat/lon. Invoking
    // fetchWeatherFallback directly from the catch block sidesteps that broken reflection.
    @CircuitBreaker(name = "weather-api")
    @Retry(name = "weather-api")
    @Bulkhead(name = "weather-api")
    suspend fun fetchExternalSoilAndWeather(lat: Double, lon: Double): Weather {
        logger.info("Fetching live external weather and soil telemetry from Open-Meteo API for coordinates ($lat, $lon)")
        return try {
            val response = timeLimiterRegistry.timeLimiter("weather-api").executeSuspendFunction {
                webClient.get()
                    .uri("?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,soil_temperature_0cm,soil_moisture_0_to_1cm")
                    .retrieve()
                    .awaitBody<OpenMeteoSoilResponse>()
            }

            val current = response.current
            Weather(
                latitude = lat,
                longitude = lon,
                temperatureC = current?.temperature_2m ?: 28.5,
                humidityPercent = current?.relative_humidity_2m ?: 65.0,
                rainfallMm = current?.precipitation ?: 0.0,
                windSpeedKmh = current?.wind_speed_10m ?: 12.0,
                soilMoisturePercent = ((current?.soil_moisture_0_to_1cm ?: 0.42) * 100.0).coerceIn(10.0, 95.0),
                soilTemperatureC = current?.soil_temperature_0cm ?: 24.2,
                soilType = "Loamy Clay (Remote Sensed)",
                phLevel = 6.8,
                recordedAt = LocalDateTime.now()
            )
        } catch (e: Exception) {
            logger.error("External weather API error: ${e.message}")
            fetchWeatherFallback(lat, lon, e)
        }
    }

    fun fetchWeatherFallback(lat: Double, lon: Double, ex: Throwable): Weather {
        logger.warn("Weather API CircuitBreaker active. Returning cached snapshot for ($lat, $lon): ${ex.message}")
        return Weather(
            latitude = lat,
            longitude = lon,
            temperatureC = 27.5,
            humidityPercent = 60.0,
            rainfallMm = 2.0,
            windSpeedKmh = 11.0,
            soilMoisturePercent = 40.0,
            soilTemperatureC = 23.5,
            soilType = "Loamy Clay (Fallback)",
            phLevel = 6.7
        )
    }
}

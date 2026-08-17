package com.farmerxential.agri.infra.weather.impl

import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.infra.weather.ExternalWeatherApiClient
import com.farmerxential.agri.infra.weather.dto.OpenMeteoSoilResponse
import com.farmerxential.agri.contracts.weather.Weather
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

@Component
class ExternalWeatherApiClientImpl(
    private val webClientBuilder: WebClient.Builder,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    private val cache: CacheService,
    private val cacheProperties: CacheProperties,
    @Value("\${external.openmeteo.url:https://api.open-meteo.com/v1/forecast}") private val openMeteoUrl: String
) : ExternalWeatherApiClient {
    private val logger = LoggerFactory.getLogger(ExternalWeatherApiClientImpl::class.java)
    private val webClient: WebClient by lazy {
        webClientBuilder.baseUrl(openMeteoUrl).build()
    }

    private fun cacheKey(lat: Double, lon: Double): String = "%.2f:%.2f".format(lat, lon)

    @CircuitBreaker(name = "weather-api", fallbackMethod = "fetchWeatherFallback")
    @Retry(name = "weather-api")
    @Bulkhead(name = "weather-api")
    override suspend fun fetchExternalSoilAndWeather(lat: Double, lon: Double): Weather = try {
        // Cache-aside: serve from Redis when warm; only a successful upstream fetch is cached.
        cache.getOrLoad(WEATHER_CACHE, cacheKey(lat, lon), cacheProperties.weather) {
            fetchFromUpstream(lat, lon)
        }
    } catch (e: Exception) {
        logger.warn(
            "Open-Meteo unavailable for ($lat, $lon), serving static fallback: {}: {}",
            e.javaClass.simpleName, e.message,
        )
        fetchWeatherFallback(lat, lon)
    }

    private suspend fun fetchFromUpstream(lat: Double, lon: Double): Weather {
        logger.info("Fetching live external weather and soil telemetry from Open-Meteo API for coordinates ($lat, $lon)")
        val response = timeLimiterRegistry.timeLimiter("weather-api").executeSuspendFunction {
            webClient.get()
                .uri("?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,soil_temperature_0cm,soil_moisture_0_to_1cm")
                .retrieve()
                .awaitBody<OpenMeteoSoilResponse>()
        }

        val current = response.current
        return Weather(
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
    }

    /** A fixed, obviously-synthetic reading. Not a cached one — there is nothing to serve. */
    fun fetchWeatherFallback(lat: Double, lon: Double): Weather {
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

    companion object {
        private const val WEATHER_CACHE = "weather_cache"
    }
}

package com.farmerxential.agri.weather

import com.fasterxml.jackson.core.type.TypeReference
import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.infra.weather.impl.ExternalWeatherApiClientImpl
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.core.codec.DecodingException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.web.reactive.function.UnsupportedMediaTypeException
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import java.time.Duration
import java.util.concurrent.TimeoutException

/** A failing Open-Meteo degrades to the static fallback reading rather than failing the request. */
class ExternalWeatherApiClientImplTest {

    /** Stands in for the cache by simply running the loader — the loader is what throws here. */
    private class PassThroughCache(private val boom: Throwable) : CacheService {
        override suspend fun <T : Any> getOrLoad(
            cacheName: String,
            key: String,
            ttl: Duration,
            type: TypeReference<T>,
            loader: suspend () -> T,
        ): T = throw boom

        override suspend fun evict(cacheName: String, key: String) = Unit
        override suspend fun clear(cacheName: String) = Unit
    }

    private fun clientThatFailsWith(boom: Throwable) = ExternalWeatherApiClientImpl(
        webClientBuilder = WebClient.builder(),
        timeLimiterRegistry = TimeLimiterRegistry.ofDefaults(),
        cache = PassThroughCache(boom),
        cacheProperties = CacheProperties(),
        openMeteoUrl = "http://127.0.0.1:1/forecast",
    )

    private val upstreamFaults = listOf(
        WebClientResponseException.create(
            HttpStatus.SERVICE_UNAVAILABLE.value(), "Service Unavailable", HttpHeaders.EMPTY, ByteArray(0), null,
        ),
        TimeoutException("weather-api timed out"),
        DecodingException("not the schema we asked for"),
        UnsupportedMediaTypeException("text/html is not JSON"),
    )

    @Test
    fun `every way Open-Meteo can fail degrades to the fallback reading`() = runTest {
        upstreamFaults.forEach { fault ->
            val weather = clientThatFailsWith(fault).fetchExternalSoilAndWeather(10.52, 7.44)

            assertEquals("Loamy Clay (Fallback)", weather.soilType, "did not fall back on $fault")
            assertEquals(10.52, weather.latitude)
        }
    }
}

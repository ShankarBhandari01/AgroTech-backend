package com.farmerxential.agri.infra.ml.impl

import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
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

@Component
class FastApiMlClientImpl(
    private val webClientBuilder: WebClient.Builder,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    @Value("\${fastapi.ml.url:http://localhost:8000}") private val mlBaseUrl: String
) : FastApiMlClient {
    private val logger = LoggerFactory.getLogger(FastApiMlClientImpl::class.java)
    private val webClient: WebClient by lazy {
        webClientBuilder.baseUrl(mlBaseUrl).build()
    }

    @CircuitBreaker(name = "fastapi-ml")
    @Retry(name = "fastapi-ml")
    @Bulkhead(name = "fastapi-ml")
    override suspend fun predictFarmer(payload: PythonFarmerPayload): PythonMlResponse {
        logger.info("Calling FastAPI ML service for farmer: ${payload.farmer_id}")
        return try {
            timeLimiterRegistry.timeLimiter("fastapi-ml").executeSuspendFunction {
                webClient.post()
                    .uri("/predict/farmer")
                    .bodyValue(payload)
                    .retrieve()
                    .awaitBody<PythonMlResponse>()
            }
        } catch (e: Exception) {
            logger.error("FastAPI ML prediction error: ${e.message}")
            predictFallback(payload, e)
        }
    }

    @CircuitBreaker(name = "fastapi-ml")
    @Bulkhead(name = "fastapi-ml")
    override suspend fun predictColdstart(payload: PythonColdstartPayload): PythonMlResponse {
        logger.info("Calling FastAPI ML coldstart analysis for coordinates: (${payload.latitude}, ${payload.longitude})")
        return try {
            timeLimiterRegistry.timeLimiter("fastapi-ml").executeSuspendFunction {
                webClient.post()
                    .uri("/predict/coldstart")
                    .bodyValue(payload)
                    .retrieve()
                    .awaitBody<PythonMlResponse>()
            }
        } catch (e: Exception) {
            logger.error("FastAPI ML coldstart error: ${e.message}")
            predictColdstartFallback(payload, e)
        }
    }

    @CircuitBreaker(name = "fastapi-ml", fallbackMethod = "healthFallback")
    @Bulkhead(name = "fastapi-ml", fallbackMethod = "healthFallback")
    override suspend fun getHealth(): Map<String, String> {
        logger.info("Calling FastAPI ML health check")
        return try {
            timeLimiterRegistry.timeLimiter("fastapi-ml").executeSuspendFunction {
                webClient.get().uri("/health").retrieve().awaitBody<Map<String, String>>()
            }
        } catch (e: Exception) {
            logger.error("FastAPI ML health check error: ${e.message}")
            throw e
        }
    }

    @CircuitBreaker(name = "fastapi-ml", fallbackMethod = "cropHealthFallback")
    @Bulkhead(name = "fastapi-ml", fallbackMethod = "cropHealthFallback")
    override suspend fun getCropHealth(): PythonMlResponse {
        logger.info("Calling FastAPI ML crop-health inference")
        return try {
            timeLimiterRegistry.timeLimiter("fastapi-ml").executeSuspendFunction {
                webClient.get().uri("/predict/crop-health").retrieve().awaitBody<PythonMlResponse>()
            }
        } catch (e: Exception) {
            logger.error("FastAPI ML crop-health error: ${e.message}")
            throw e
        }
    }

    fun healthFallback(ex: Throwable): Map<String, String> {
        return mapOf("status" to "unavailable")
    }

    fun cropHealthFallback(ex: Throwable): PythonMlResponse {
        logger.warn("CircuitBreaker active. Returning fallback crop-health result: ${ex.message}")
        return PythonMlResponse(status = "FALLBACK", top_risk_factors = listOf("Crop Health Service Unavailable"))
    }

    fun predictFallback(payload: PythonFarmerPayload, ex: Throwable): PythonMlResponse {
        logger.warn("CircuitBreaker active. Returning fallback prediction for farmer ${payload.farmer_id}: ${ex.message}")
        return PythonMlResponse(
            status = "FALLBACK",
            risk_score_percent = 45.0,
            disease_type = "Early Leaf Moisture Stress (Fallback)",
            top_risk_factors = listOf("High Relative Humidity", "ML Service Unavailable")
        )
    }

    fun predictColdstartFallback(payload: PythonColdstartPayload, ex: Throwable): PythonMlResponse {
        logger.warn("CircuitBreaker active. Returning fallback coldstart result: ${ex.message}")
        return PythonMlResponse(
            status = "FALLBACK",
            ndvi = 0.75,
            yield_forecast = "4.2 MT/Ha",
            top_risk_factors = listOf("Satellite Telemetry Fallback")
        )
    }
}

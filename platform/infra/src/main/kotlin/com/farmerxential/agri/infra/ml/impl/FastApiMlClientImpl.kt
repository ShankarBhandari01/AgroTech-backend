package com.farmerxential.agri.infra.ml.impl

import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonCropHealthResponse
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.ml.dto.PythonOutcomeAck
import com.farmerxential.agri.infra.ml.dto.PythonOutcomePayload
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
    override suspend fun getCropHealth(latitude: Double, longitude: Double): PythonCropHealthResponse {
        logger.info("Calling FastAPI ML crop-health inference for ($latitude, $longitude)")
        return try {
            timeLimiterRegistry.timeLimiter("fastapi-ml").executeSuspendFunction {
                webClient.get()
                    .uri { builder ->
                        builder.path("/predict/crop-health")
                            .queryParam("latitude", latitude)
                            .queryParam("longitude", longitude)
                            .build()
                    }
                    .retrieve()
                    .awaitBody<PythonCropHealthResponse>()
            }
        } catch (e: Exception) {
            logger.error("FastAPI ML crop-health error: ${e.message}")
            throw e
        }
    }

    // No fallback: an outcome report is a write. Silently swallowing it would drop the label the
    // whole feedback loop exists to collect, so the caller is told and can retry.
    @CircuitBreaker(name = "fastapi-ml")
    @Retry(name = "fastapi-ml")
    @Bulkhead(name = "fastapi-ml")
    override suspend fun recordOutcome(payload: PythonOutcomePayload): PythonOutcomeAck {
        logger.info("Recording field outcome for ${payload.field_id} (prediction ${payload.prediction_id})")
        return timeLimiterRegistry.timeLimiter("fastapi-ml").executeSuspendFunction {
            webClient.post()
                .uri("/outcomes")
                .bodyValue(payload)
                .retrieve()
                .awaitBody<PythonOutcomeAck>()
        }
    }

    fun healthFallback(ex: Throwable): Map<String, String> {
        return mapOf("status" to "unavailable")
    }

    fun cropHealthFallback(latitude: Double, longitude: Double, ex: Throwable): PythonCropHealthResponse {
        logger.warn("CircuitBreaker active. Returning fallback crop-health result: ${ex.message}")
        return PythonCropHealthResponse(available = false, reason = "Crop Health Service Unavailable")
    }

    // Fallbacks report "unavailable", never a plausible-looking number. A fabricated risk score is
    // worse than an absent one: it is indistinguishable from a real assessment downstream, and the
    // old fallback's 45.0 with an invented disease name was exactly that.
    fun predictFallback(payload: PythonFarmerPayload, ex: Throwable): PythonMlResponse {
        logger.warn("CircuitBreaker active. Returning fallback prediction for farmer ${payload.farmer_id}: ${ex.message}")
        return PythonMlResponse(
            status = FALLBACK,
            field_id = payload.farmer_id,
            top_risk_factors = listOf("ML service unavailable — no assessment produced")
        )
    }

    fun predictColdstartFallback(payload: PythonColdstartPayload, ex: Throwable): PythonMlResponse {
        logger.warn("CircuitBreaker active. Returning fallback coldstart result: ${ex.message}")
        return PythonMlResponse(
            status = FALLBACK,
            field_id = "coldstart-${payload.latitude}-${payload.longitude}",
            top_risk_factors = listOf("ML service unavailable — no assessment produced")
        )
    }

    companion object {
        const val FALLBACK = "FALLBACK"
    }
}

package com.farmerxential.agri.infra.ml

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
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

data class PythonFarmerPayload(
    val farmer_id: String,
    val model_name: String = "farmerXential_powerful_model",
    val model_alias: String = "prod"
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class PythonColdstartPayload(
    val latitude: Double,
    val longitude: Double,
    val state: String? = null,
    val crop_type: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonMlResponse(
    val status: String = "OK",
    val risk_score_percent: Double? = null,
    val disease_type: String? = null,
    val probabilities: Map<String, Double>? = null,
    val top_risk_factors: List<String>? = null,
    val ndvi: Double? = null,
    val yield_forecast: String? = null
)

@Component
class FastApiMlClient(
    private val webClientBuilder: WebClient.Builder,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    @Value("\${fastapi.ml.url:http://localhost:8000}") private val mlBaseUrl: String
) {
    private val logger = LoggerFactory.getLogger(FastApiMlClient::class.java)
    private val webClient: WebClient by lazy {
        webClientBuilder.baseUrl(mlBaseUrl).build()
    }

    // The @TimeLimiter *annotation* only supports methods returning CompletionStage/Future — a
    // Kotlin suspend function compiles to a plain Object-returning method with an appended
    // Continuation parameter, which the annotation's AOP aspect can't recognize (unlike
    // @CircuitBreaker/@Retry/@Bulkhead, which resilience4j-kotlin ships dedicated coroutine-aware
    // aspects for). This surfaced at runtime, not compile time: every call failed with
    // "has unsupported by @TimeLimiter return type. CompletionStage expected." Calling the same
    // named, application.yml-configured TimeLimiter instance programmatically via
    // executeSuspendFunction (resilience4j-kotlin's suspend-aware extension) gets the identical
    // configured timeout without that incompatibility — and applies it per retry attempt rather
    // than to the whole retry sequence, which is the correct semantics anyway.
    //
    // No `fallbackMethod=` here (unlike healthFallback below) — resilience4j-spring6 resolves a
    // named fallback by reflecting on the compiled parameter types of BOTH the decorated method
    // and the candidate fallback, requiring the candidate's shape to be exactly
    // [decorated method's own compiled params..., Throwable]. For a suspend original method, that
    // compiled shape already ends in a Continuation (Kotlin always appends it last, no matter
    // where `ex: Throwable` sits in source), so the ONLY fallback shape resilience4j can ever
    // resolve for it is a bare `(ex: Throwable)` single-arg one — anything needing the original
    // call's own arguments (payload here) is structurally unreachable through the annotation and
    // silently never matches, silently propagating the raw exception instead of falling back
    // (confirmed live — this is exactly what happened before this fix). Calling predictFallback
    // directly from the catch block sidesteps that reflection entirely.
    @CircuitBreaker(name = "fastapi-ml")
    @Retry(name = "fastapi-ml")
    @Bulkhead(name = "fastapi-ml")
    suspend fun predictFarmer(payload: PythonFarmerPayload): PythonMlResponse {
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
    suspend fun predictColdstart(payload: PythonColdstartPayload): PythonMlResponse {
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

    // getHealth takes no real parameters, so its fallback's required shape collapses to exactly
    // the bare `(ex: Throwable)` case the annotation CAN resolve — kept as annotation-driven
    // since there's no structural mismatch here (unlike the two methods above).
    @CircuitBreaker(name = "fastapi-ml", fallbackMethod = "healthFallback")
    @Bulkhead(name = "fastapi-ml", fallbackMethod = "healthFallback")
    suspend fun getHealth(): Map<String, String> {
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

    // Mirrors Nest's ML.client.ts getCropHealth() — GET /predict/crop-health, no request body,
    // a genuinely distinct FastAPI endpoint from /predict/farmer and /predict/coldstart.
    @CircuitBreaker(name = "fastapi-ml", fallbackMethod = "cropHealthFallback")
    @Bulkhead(name = "fastapi-ml", fallbackMethod = "cropHealthFallback")
    suspend fun getCropHealth(): PythonMlResponse {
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

    fun healthFallback(ex: Throwable): Any {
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

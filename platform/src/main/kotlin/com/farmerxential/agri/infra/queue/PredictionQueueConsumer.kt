package com.farmerxential.agri.infra.queue

import com.farmerxential.agri.core.aspect.Trace
import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.events.HighRiskFarmerDetectedEvent
import com.farmerxential.agri.core.events.PredictionCompletedEvent
import com.farmerxential.agri.core.events.PredictionFailedEvent
import com.farmerxential.agri.core.events.PredictionStartedEvent
import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonCropHealthResponse
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.ml.dto.PythonSpectralIndices
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.redisson.RedissonShutdownException
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component




/**
 * Pure Queue Processor: Polls Redisson queue, executes ML model inference via FastAPI client,
 * and publishes domain events for listeners to persist state and notify clients.
 */
@Component
internal class PredictionQueueConsumer(
    private val queue: MlTaskQueue,
    private val mlClient: FastApiMlClient,
    private val eventPublisher: ApplicationEventPublisher,
    private val objectMapper: ObjectMapper
) {

    /** `MLTaskType.CROP_HEALTH` input. Coordinate-scoped since the endpoint became a real measurement. */
    private data class CropHealthInputPayload(
        val latitude: Double? = null,
        val longitude: Double? = null
    )

    private data class ColdstartInputPayload(
        val latitude: Double,
        val longitude: Double,
        val state: String? = null,
        val cropType: String? = null
    )

    private data class FarmerInputPayload(
        val farmerId: String,
        val modelName: String? = null,
        val modelAlias: String? = null
    )
    private val logger = LoggerFactory.getLogger(PredictionQueueConsumer::class.java)

    @EventListener(ApplicationReadyEvent::class)
    fun startQueueListener() {
        logger.info("[QUEUE CONSUMER] Redisson Blocking Queue Worker initialized and listening on queue 'prediction_ml_queue'")
        CoroutineScope(Dispatchers.IO).launch {
            while (true) {
                try {
                    val job = queue.pollJob(timeoutSeconds = 5)
                    if (job != null) {
                        processJob(job)
                    }
                } catch (e: RedissonShutdownException) {
                    logger.warn("[QUEUE CONSUMER] Redisson client is shut down; stopping queue listener")
                    break
                } catch (e: Exception) {
                    logger.error("[QUEUE CONSUMER] Error processing queue item", e)
                    delay(2000)
                }
            }
        }
    }
    @Trace
    private suspend fun processJob(job: QueueTaskJob) {
        logger.info("[QUEUE CONSUMER] Processing job: ${job.jobId} for tenant ${job.tenantId}")

        eventPublisher.publishEvent(PredictionStartedEvent(job.jobId, job.tenantId, job.taskType))

        try {
            val startedAtMs = System.currentTimeMillis()
            val result = callMlService(job)
            val executionTimeMs = (System.currentTimeMillis() - startedAtMs).toInt()

            eventPublisher.publishEvent(
                PredictionCompletedEvent(
                    jobId = job.jobId,
                    tenantId = job.tenantId,
                    taskType = job.taskType,
                    result = result,
                    executionTimeMs = executionTimeMs
                )
            )

            // Trigger high risk alert only on a real assessment. A degraded (FALLBACK) result now
            // carries no score at all, so an ML outage can no longer raise or suppress an alert.
            val riskScore = result.risk_score_percent
            if (riskScore != null && riskScore >= HIGH_RISK_THRESHOLD) {
                eventPublisher.publishEvent(
                    HighRiskFarmerDetectedEvent(
                        farmerId = job.jobId,
                        tenantId = job.tenantId,
                        riskScore = riskScore,
                        // Which hazard actually drives this — replaces the old `disease_type`, which
                        // was read from the top level of a response that nested it, and so was
                        // always null on a real result.
                        dominantHazard = result.dominantHazard,
                        recommendedAction = result.recommended_action
                    )
                )
            }
        } catch (e: Exception) {
            logger.error("[QUEUE CONSUMER] Job ${job.jobId} failed", e)
            eventPublisher.publishEvent(
                PredictionFailedEvent(
                    jobId = job.jobId,
                    tenantId = job.tenantId,
                    taskType = job.taskType,
                    error = e.message ?: "Unknown error"
                )
            )
        }
    }

    private suspend fun callMlService(job: QueueTaskJob): PythonMlResponse {
        return when (job.taskType) {
            MLTaskType.CROP_HEALTH.name -> {
                val input = objectMapper.readValue(job.payload, CropHealthInputPayload::class.java)
                val lat = input.latitude
                val lon = input.longitude
                // Legacy jobs were enqueued with an empty payload, because the endpoint used to
                // return random values and needed no inputs. Fail loudly rather than guessing a
                // location — a Crop Health Index for the wrong field is worse than none.
                require(lat != null && lon != null) {
                    "CROP_HEALTH job ${job.jobId} has no coordinates; re-enqueue with latitude/longitude"
                }
                mlClient.getCropHealth(lat, lon).toMlResponse(job.jobId)
            }
            MLTaskType.FARMER_RISK.name, MLTaskType.FARMER_CROP_VULNERABILITY.name -> {
                val input = objectMapper.readValue(job.payload, FarmerInputPayload::class.java)
                val payload = if (input.modelName != null && input.modelAlias != null) {
                    PythonFarmerPayload(farmer_id = input.farmerId, model_name = input.modelName, model_alias = input.modelAlias)
                } else {
                    PythonFarmerPayload(farmer_id = input.farmerId)
                }
                mlClient.predictFarmer(payload)
            }
            else -> {
                val input = objectMapper.readValue(job.payload, ColdstartInputPayload::class.java)
                mlClient.predictColdstart(
                    PythonColdstartPayload(
                        latitude = input.latitude,
                        longitude = input.longitude,
                        state = input.state,
                        crop_type = input.cropType
                    )
                )
            }
        }
    }

    private companion object {
        const val HIGH_RISK_THRESHOLD = 70.0
    }
}

/**
 * Project the crop-health response onto the common [PythonMlResponse] shape so persistence,
 * WebSocket broadcast and the risk threshold stay uniform across task types. Crop health is a
 * measured *state*, not a forecast, so it carries no risk score — and deliberately does not
 * synthesise one, which is why the high-risk branch never fires for this task type.
 */
private fun PythonCropHealthResponse.toMlResponse(jobId: String) = PythonMlResponse(
    status = if (available) "OK" else "UNAVAILABLE",
    field_id = jobId,
    crop_health = crop_health,
    spatiotemporal_indices = observed?.let {
        PythonSpectralIndices(
            ndvi = it["ndvi"],
            ndwi = it["ndwi"],
            evi = it["evi"],
            canopy_stress_status = crop_health?.status,
            source = if (available) "sentinel-2" else "unavailable",
            sensing_date = sensing_date
        )
    },
    top_risk_factors = listOfNotNull(reason)
)

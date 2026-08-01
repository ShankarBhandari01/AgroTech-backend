package com.farmerxential.agri.infra.queue

import com.farmerxential.agri.core.aspect.Trace
import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.events.HighRiskFarmerDetectedEvent
import com.farmerxential.agri.core.events.PredictionCompletedEvent
import com.farmerxential.agri.core.events.PredictionFailedEvent
import com.farmerxential.agri.core.events.PredictionStartedEvent
import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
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

            // Trigger high risk alert event if risk score exceeds threshold (>= 70%)
            val riskScore = result.risk_score_percent ?: 0.0
            if (riskScore >= 70.0) {
                eventPublisher.publishEvent(
                    HighRiskFarmerDetectedEvent(
                        farmerId = job.jobId,
                        tenantId = job.tenantId,
                        riskScore = riskScore,
                        diseaseType = result.disease_type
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
            MLTaskType.CROP_HEALTH.name -> mlClient.getCropHealth()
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
}

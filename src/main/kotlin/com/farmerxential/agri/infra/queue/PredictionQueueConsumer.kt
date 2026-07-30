package com.farmerxential.agri.infra.queue

import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.events.PredictionCompletedEvent
import com.farmerxential.agri.core.events.PredictionFailedEvent
import com.farmerxential.agri.core.events.PredictionStartedEvent
import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.websocket.AppNotificationWebSocketHandler
import com.farmerxential.agri.infra.websocket.NotificationPayload
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import io.r2dbc.postgresql.codec.Json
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
import java.time.LocalDateTime
import java.util.UUID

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
 * The actual worker behind the prediction job lifecycle: polls the Redisson queue that
 * PredictionService enqueues jobs onto, calls the real FastAPI ML service, and persists the
 * queued -> running -> completed/failed transition on the farmer_predictions row (job.jobId is
 * that row's id). Branches on job.taskType to call the right FastAPI endpoint — FARMER_RISK and
 * FARMER_CROP_VULNERABILITY jobs carry a farmerId payload and hit /predict/farmer, everything
 * else is treated as coordinate-based and hits /predict/coldstart (this used to be hardcoded to
 * always call predictColdstart regardless of taskType, silently mishandling every farmer-linked
 * job — including the auto-enqueue fired at farmer registration). Publishes
 * PredictionStartedEvent/PredictionCompletedEvent/PredictionFailedEvent as observability hooks
 * (see PredictionEventListener) — those events aren't what drives the DB write here, this
 * consumer already has direct repository access.
 */
@Component
class PredictionQueueConsumer(
    private val queueService: RedissonQueueService,
    private val webSocketHandler: AppNotificationWebSocketHandler,
    private val predictionRepository: FarmerPredictionRepositoryPort,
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
                    val job = queueService.pollJob(timeoutSeconds = 5)
                    if (job != null) {
                        processJob(job)
                    }
                } catch (e: RedissonShutdownException) {
                    // The Redis client is gone for good in this JVM instance (app shutdown, or a
                    // DevTools restart tearing down the old context) — retrying is pointless, and
                    // without this special case the catch-all below retries with no backoff,
                    // spinning this loop as fast as the CPU allows and flooding logs/disk within
                    // seconds (this has actually happened, twice).
                    logger.warn("[QUEUE CONSUMER] Redisson client is shut down; stopping queue listener")
                    break
                } catch (e: Exception) {
                    logger.error("[QUEUE CONSUMER] Error processing queue item", e)
                    delay(2000)
                }
            }
        }
    }

    private suspend fun processJob(job: QueueTaskJob) {
        logger.info("[QUEUE CONSUMER] Processing job: ${job.jobId} for tenant ${job.tenantId}")

        val predictionId = job.jobId.toUuidOrNull() ?: run {
            logger.warn("[QUEUE CONSUMER] Job ID ${job.jobId} is not a prediction row UUID, skipping")
            return
        }
        val prediction = predictionRepository.findById(predictionId) ?: run {
            logger.warn("[QUEUE CONSUMER] No farmer_predictions row for job ${job.jobId}, skipping")
            return
        }

        eventPublisher.publishEvent(PredictionStartedEvent(job.jobId, job.tenantId, job.taskType))
        predictionRepository.save(prediction.copy(status = PredictionStatus.RUNNING.dbValue, updatedAt = LocalDateTime.now()))

        try {
            val startedAtMs = System.currentTimeMillis()
            val result = callMlService(job)
            val executionTimeMs = (System.currentTimeMillis() - startedAtMs).toInt()

            predictionRepository.save(
                prediction.copy(
                    status = PredictionStatus.COMPLETED.dbValue,
                    result = Json.of(objectMapper.writeValueAsString(result)),
                    confidence = result.risk_score_percent?.let { it / 100.0 },
                    executionTimeMs = executionTimeMs,
                    updatedAt = LocalDateTime.now()
                )
            )
            eventPublisher.publishEvent(PredictionCompletedEvent(job.jobId, job.tenantId, result))

            webSocketHandler.broadcastStatus(
                NotificationPayload(
                    status = PredictionStatus.COMPLETED.dbValue,
                    jobId = job.jobId,
                    tenantId = job.tenantId,
                    taskType = job.taskType,
                    result = result
                )
            )
        } catch (e: Exception) {
            logger.error("[QUEUE CONSUMER] Job ${job.jobId} failed", e)
            predictionRepository.save(
                prediction.copy(
                    status = PredictionStatus.FAILED.dbValue,
                    errorMessage = e.message,
                    updatedAt = LocalDateTime.now()
                )
            )
            eventPublisher.publishEvent(PredictionFailedEvent(job.jobId, job.tenantId, e.message ?: "Unknown error"))

            webSocketHandler.broadcastStatus(
                NotificationPayload(
                    status = PredictionStatus.FAILED.dbValue,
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
            // Not farmer-scoped, no coordinate payload either — a distinct FastAPI endpoint,
            // matching Nest's prediction.service.ts watchPrediction() branching on this taskType.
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

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}

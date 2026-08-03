package com.farmerxential.agri.core.events

import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.websocket.NotificationPayload
import com.farmerxential.agri.infra.websocket.RealtimeNotificationPublisher
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import io.r2dbc.postgresql.codec.Json
import org.slf4j.LoggerFactory
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.UUID

data class PredictionStartedEvent(
    val jobId: String,
    val tenantId: String,
    val taskType: String
)

data class PredictionCompletedEvent(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val result: PythonMlResponse,
    val executionTimeMs: Int
)

data class PredictionFailedEvent(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val error: String
)

data class HighRiskFarmerDetectedEvent(
    val farmerId: String,
    val tenantId: String,
    val riskScore: Double,
    val diseaseType: String? = null
)

/** Raised when a newly-registered farmer needs admin verification (created PENDING, not auto-approved). */
data class FarmerPendingReviewEvent(
    val farmerId: String,
    val tenantId: String,
    val farmerName: String
)

/**
 * Event-driven listener handling all side-effects of prediction job lifecycles:
 * 1. Database persistence (Postgres farmer_predictions & farmer_profiles row updates via R2DBC).
 * 2. Real-time WebSocket broadcasting to connected tenant users.
 * 3. High-risk alert detection and logging.
 */
@Component
class PredictionEventListener(
    private val notificationPublisher: RealtimeNotificationPublisher,
    private val predictionRepository: FarmerPredictionRepositoryPort,
    private val farmerRepository: FarmerRepositoryPort,
    private val objectMapper: ObjectMapper
) {
    private val logger = LoggerFactory.getLogger(PredictionEventListener::class.java)

    @EventListener
    suspend fun handlePredictionStarted(event: PredictionStartedEvent) {
        logger.info("[EVENT] Prediction started: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}")

        val predictionId = event.jobId.toUuidOrNull() ?: return
        val prediction = predictionRepository.findById(predictionId) ?: return

        predictionRepository.save(
            prediction.copy(
                status = PredictionStatus.RUNNING.dbValue,
                updatedAt = LocalDateTime.now()
            )
        )

        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = PredictionStatus.RUNNING.dbValue,
                jobId = event.jobId,
                tenantId = event.tenantId,
                taskType = event.taskType
            )
        )
    }

    @EventListener
    suspend fun handlePredictionCompleted(event: PredictionCompletedEvent) {
        logger.info("[EVENT] Prediction completed: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}")

        val predictionId = event.jobId.toUuidOrNull() ?: return
        val prediction = predictionRepository.findById(predictionId) ?: return

        val riskScorePercent = event.result.risk_score_percent ?: 0.0

        // 1. Persist to farmer_predictions table
        predictionRepository.save(
            prediction.copy(
                status = PredictionStatus.COMPLETED.dbValue,
                result = Json.of(objectMapper.writeValueAsString(event.result)),
                confidence = riskScorePercent / 100.0,
                executionTimeMs = event.executionTimeMs,
                updatedAt = LocalDateTime.now()
            )
        )

        // Persist updated vulnerability_score into farmer_profiles table
        val targetFarmerId = prediction.farmerId ?: prediction.entityId?.toUuidOrNull()
        if (targetFarmerId != null) {
            try {
                val farmer = farmerRepository.findByUserId(targetFarmerId) ?: farmerRepository.findById(targetFarmerId)
                if (farmer != null) {
                    farmerRepository.update(farmer.copy(vulnerabilityScore = riskScorePercent, updatedAt = LocalDateTime.now()))
                    logger.info("[EVENT] Successfully updated farmer_profiles vulnerability_score=${riskScorePercent}% for farmer=${farmer.userId}")
                }
            } catch (e: Exception) {
                logger.error("[EVENT] Failed to update farmer_profiles vulnerability_score for farmer=$targetFarmerId: ${e.message}")
            }
        }

        // Broadcast status update via WebSocket
        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = PredictionStatus.COMPLETED.dbValue,
                jobId = event.jobId,
                tenantId = event.tenantId,
                taskType = event.taskType,
                result = event.result
            )
        )
    }

    @EventListener
    suspend fun handlePredictionFailed(event: PredictionFailedEvent) {
        logger.error("[EVENT] Prediction failed: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}, Error=${event.error}")

        val predictionId = event.jobId.toUuidOrNull() ?: return
        val prediction = predictionRepository.findById(predictionId) ?: return

        predictionRepository.save(
            prediction.copy(
                status = PredictionStatus.FAILED.dbValue,
                errorMessage = event.error,
                updatedAt = LocalDateTime.now()
            )
        )

        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = PredictionStatus.FAILED.dbValue,
                jobId = event.jobId,
                tenantId = event.tenantId,
                taskType = event.taskType,
                error = event.error
            )
        )
    }

    @EventListener
    fun handleHighRiskFarmerDetected(event: HighRiskFarmerDetectedEvent) {
        logger.warn("[ALERT] High Risk Farmer Detected: Farmer=${event.farmerId}, Tenant=${event.tenantId}, RiskScore=${event.riskScore}%")

        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = "HIGH_RISK_FARMER_DETECTED",
                jobId = event.farmerId,
                tenantId = event.tenantId,
                result = mapOf("riskScore" to event.riskScore, "diseaseType" to event.diseaseType)
            )
        )
    }

    @EventListener
    fun handleFarmerPendingReview(event: FarmerPendingReviewEvent) {
        logger.info("[REVIEW] Farmer pending review: Farmer=${event.farmerId} (${event.farmerName}), Tenant=${event.tenantId}")

        // Targeted to reviewer roles via audienceRoles — the socket layer only delivers it to
        // admins/owners, so extension workers never receive another user's pending-review alert.
        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = "FARMER_PENDING_REVIEW",
                jobId = event.farmerId,
                tenantId = event.tenantId,
                taskType = "FARMER_REVIEW",
                result = mapOf("farmerId" to event.farmerId, "farmerName" to event.farmerName),
                audienceRoles = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
            )
        )
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}

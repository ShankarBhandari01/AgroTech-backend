package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.core.events.HighRiskFarmerDetectedEvent
import com.farmerxential.agri.core.events.FarmerPendingReviewEvent
import com.farmerxential.agri.core.events.PredictionCompletedEvent
import com.farmerxential.agri.core.events.PredictionFailedEvent
import com.farmerxential.agri.core.events.PredictionStartedEvent
import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.notifications.HighRiskFarmerDetected
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.ml.impl.FastApiMlClientImpl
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
    private val objectMapper: ObjectMapper,
    private val notificationDispatcher: NotificationDispatcher
) {
    private val logger = LoggerFactory.getLogger(PredictionEventListener::class.java)

    @EventListener
    suspend fun handlePredictionStarted(event: PredictionStartedEvent) {
        TenantContext.withTenant(event.tenantId) { onPredictionStarted(event) }
    }

    private suspend fun onPredictionStarted(event: PredictionStartedEvent) {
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
                taskType = event.taskType,
                // Admins only, like the rest of this job's lifecycle. Progress on a named job is
                // still information about one tenant's farm — leaving it open would let a farmer
                // watch another holding being assessed even if the result is withheld.
                audienceRoles = ADMIN_AUDIENCE
            )
        )
    }

    @EventListener
    suspend fun handlePredictionCompleted(event: PredictionCompletedEvent) {
        TenantContext.withTenant(event.tenantId) { onPredictionCompleted(event) }
    }

    private suspend fun onPredictionCompleted(event: PredictionCompletedEvent) {
        logger.info("[EVENT] Prediction completed: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}")

        val predictionId = event.jobId.toUuidOrNull() ?: return
        val prediction = predictionRepository.findById(predictionId) ?: return

        val degraded = event.result.status == FastApiMlClientImpl.FALLBACK
        val riskScorePercent = event.result.risk_score_percent

        // 1. Persist to farmer_predictions table.
        // `confidence` now carries the combined hazard probability, a calibrated quantity, rather
        // than risk_score/100 — which is a loss *rate* and was only ever in that column because
        // nothing better existed. `modelVersion` comes from the artifact that produced the result
        // instead of the hardcoded "v1.0", so a stored row is traceable to a specific model.
        predictionRepository.save(
            prediction.copy(
                status = PredictionStatus.COMPLETED.dbValue,
                result = Json.of(objectMapper.writeValueAsString(event.result)),
                confidence = event.result.confidence,
                modelVersion = event.result.model_version ?: prediction.modelVersion,
                executionTimeMs = event.executionTimeMs,
                updatedAt = LocalDateTime.now()
            )
        )

        // Persist updated vulnerability_score into farmer_profiles table.
        // Skipped on a degraded result: the fallback carries no score, and writing a placeholder
        // into farmer_profiles makes an outage indistinguishable from a real low-risk assessment.
        val targetFarmerId = prediction.farmerId ?: prediction.entityId?.toUuidOrNull()
        if (targetFarmerId != null && riskScorePercent != null && !degraded) {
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

        // Broadcast status update via WebSocket.
        //
        // audienceRoles is NOT optional here. `result` is the whole PythonMlResponse for one farm —
        // risk_score_percent, expected_loss_usd, the field id — and an absent audience means every
        // authenticated socket in the tenant, which includes the tenant's FARMER accounts. A farmer
        // holding a dashboard login would have received another farm's loss estimate.
        //
        // Admins of that tenant only, matching the high-risk alert. A model's loss estimate for a
        // named holding is the organisation's assessment of one of its farmers; who is told and
        // what they are asked to do about it is the admin's call to route, not something a field
        // worker reads unprompted. The tenant half is structural — delivery requires the payload's
        // tenant to match the session's.
        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = PredictionStatus.COMPLETED.dbValue,
                jobId = event.jobId,
                tenantId = event.tenantId,
                taskType = event.taskType,
                result = event.result,
                audienceRoles = ADMIN_AUDIENCE
            )
        )
    }

    @EventListener
    suspend fun handlePredictionFailed(event: PredictionFailedEvent) {
        TenantContext.withTenant(event.tenantId) { onPredictionFailed(event) }
    }

    private suspend fun onPredictionFailed(event: PredictionFailedEvent) {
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
                error = event.error,
                // Admins only. A failure names the job and carries the error text, and a farmer
                // has nothing to do with either — the person who retries it is the admin.
                audienceRoles = ADMIN_AUDIENCE
            )
        )
    }

    @EventListener
    suspend fun handleHighRiskFarmerDetected(event: HighRiskFarmerDetectedEvent) {
        logger.warn("[ALERT] High Risk Farmer Detected: Farmer=${event.farmerId}, Tenant=${event.tenantId}, RiskScore=${event.riskScore}%")

        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = "HIGH_RISK_FARMER_DETECTED",
                jobId = event.farmerId,
                tenantId = event.tenantId,
                result = mapOf(
                "riskScore" to event.riskScore,
                "dominantHazard" to event.dominantHazard,
                "recommendedAction" to event.recommendedAction
            ),
                // The admins of the tenant the farmer is registered with, and nobody else. An
                // absent audience would mean every authenticated socket in the tenant, FARMER
                // logins included — one farmer told that another's holding is at risk, score
                // attached. The tenant half is already structural: delivery requires the payload's
                // tenant to match the session's. Must stay in step with
                // HighRiskFarmerDetected.inboxAudienceRoles; the bell and the socket disagreeing
                // reads as flakiness rather than as a rule.
                audienceRoles = ADMIN_AUDIENCE
            )
        )

        // The socket reaches whoever is connected right now; the row is what makes the
        // notification exist for anybody who was not. Both, not either.
        //
        // withTenant is what puts app.tenant_id on the connection the insert acquires. Without it
        // RLS refuses the write and the row silently never appears — the failure mode that looks
        // exactly like "nothing happened".
        val tenantUuid = event.tenantId.toUuidOrNull()
        val farmerUuid = event.farmerId.toUuidOrNull()
        if (tenantUuid == null || farmerUuid == null) {
            logger.warn("Skipping inbox dispatch: unparseable ids tenant=${event.tenantId} farmer=${event.farmerId}")
            return
        }
        runCatching {
            TenantContext.withTenant(event.tenantId) {
                notificationDispatcher.dispatch(
                    HighRiskFarmerDetected(
                        tenantId = tenantUuid,
                        farmerId = farmerUuid,
                        riskScore = event.riskScore,
                        dominantHazard = event.dominantHazard,
                        recommendedAction = event.recommendedAction
                        // no farmerName: HighRiskFarmerDetectedEvent does not carry one, and the
                        // body reads "A farmer crossed..." rather than paying a query for a word
                        // the deep link makes redundant.
                    )
                )
            }
        }.onFailure { logger.error("Inbox dispatch failed for high-risk farmer ${event.farmerId}", it) }
    }

    @EventListener
    suspend fun handleFarmerPendingReview(event: FarmerPendingReviewEvent) {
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
                audienceRoles = ADMIN_AUDIENCE
            )
        )

        // The socket reaches whoever is connected right now; the row is what makes the
        // notification exist for anybody who was not. Both, not either.
        //
        // withTenant is what puts app.tenant_id on the connection the insert acquires. Without it
        // RLS refuses the write and the row silently never appears — the failure mode that looks
        // exactly like "nothing happened".
        val tenantUuid = event.tenantId.toUuidOrNull()
        val farmerUuid = event.farmerId.toUuidOrNull()
        if (tenantUuid == null || farmerUuid == null) {
            logger.warn("Skipping inbox dispatch: unparseable ids tenant=${event.tenantId} farmer=${event.farmerId}")
            return
        }
        runCatching {
            TenantContext.withTenant(event.tenantId) {
                notificationDispatcher.dispatch(
                    FarmerPendingReview(
                        tenantId = tenantUuid,
                        farmerId = farmerUuid,
                        farmerName = event.farmerName
                    )
                )
            }
        }.onFailure { logger.error("Inbox dispatch failed for pending review ${event.farmerId}", it) }
    }

    private companion object {
        /**
         * Every realtime message this listener sends goes to the administrators of the tenant the
         * farm belongs to, and nobody else. One constant rather than five literals so they cannot
         * drift apart — an audience that is right on four call sites and absent on the fifth is
         * exactly how a farmer ends up seeing another holding's risk score, and it was absent on
         * three of them until this was written down.
         *
         * There is no farmer portal yet. When there is, a farmer should see alerts about their OWN
         * farm — which role targeting cannot express, and which the per-session registry in
         * AppNotificationWebSocketHandler already carries the user id for. Add a per-user listener
         * then. Do NOT widen this list to FARMER: that would show every farmer everyone else's.
         */
        val ADMIN_AUDIENCE = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}

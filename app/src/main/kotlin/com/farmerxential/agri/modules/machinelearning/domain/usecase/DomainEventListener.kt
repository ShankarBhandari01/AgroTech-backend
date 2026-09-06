package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.core.events.HighRiskFarmerDetectedEvent
import com.farmerxential.agri.core.events.FarmerPendingReviewEvent
import com.farmerxential.agri.core.notifications.FarmerSubmittedForReview
import com.farmerxential.agri.core.events.PredictionCompletedEvent
import com.farmerxential.agri.core.events.PredictionFailedEvent
import com.farmerxential.agri.core.events.PredictionStartedEvent
import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.notifications.HighRiskFarmerDetected
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.core.notifications.NotificationEvent
import com.farmerxential.agri.core.notifications.PredictionFailed
import com.farmerxential.agri.core.notifications.PredictionCompleted
import com.farmerxential.agri.core.notifications.PredictionRunning
import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.ml.impl.FastApiMlClientImpl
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
 * The single consumer of `core.events` — every type in that package is handled here, which is what
 * the name is meant to let you verify at a glance.
 *
 * It is no longer only about predictions, which is why it is no longer called
 * PredictionEventListener: FarmerPendingReviewEvent is published by the users module when somebody
 * registers, and has nothing to do with the model.
 *
 * Two side effects per event, in this order and deliberately not conditional on each other:
 *   1. persistence — farmer_predictions and farmer_profiles, via R2DBC;
 *   2. one notification dispatch, which the dispatcher fans out to the inbox, the socket and the
 *      outbox from a single audience declared on the event.
 *
 * It builds no NotificationPayload and holds no RealtimeNotificationPublisher. It used to do both,
 * and stating the audience twice per event is how three of five broadcasts ended up with none.
 *
 * NOTE on placement: this sits under modules/machinelearning because four of the five events are
 * ML-derived, but it also handles a users-module event. Moving it would add feature edges the
 * architecture ledger would have to absorb, so it stays put — flagged rather than churned.
 */
@Component
class DomainEventListener(
    private val predictionRepository: FarmerPredictionRepositoryPort,
    private val farmerRepository: FarmerRepositoryPort,
    private val objectMapper: ObjectMapper,
    private val notificationDispatcher: NotificationDispatcher
) {
    private val logger = LoggerFactory.getLogger(DomainEventListener::class.java)

    @EventListener
    suspend fun handlePredictionStarted(event: PredictionStartedEvent) {
        TenantContext.withTenant(event.tenantId) { onPredictionStarted(event) }
    }

    private suspend fun onPredictionStarted(event: PredictionStartedEvent) {
        logger.info("[EVENT] Prediction started: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}")

        // Bookkeeping first, then the notification — but the notification is NOT conditional on it.
        // Both statements below used to sit inline, and their `?: return` guards returned from the
        // whole handler: an unparseable job id or a missing prediction row silently skipped the
        // dispatch, leaving whoever was watching the dashboard on a spinner that never resolved.
        // A row we cannot find is a data problem; the job still finished, and saying so is still
        // true.
        recordStarted(event)

        dispatchQuietly(event.tenantId) { tenantUuid ->
            PredictionRunning(tenantId = tenantUuid, jobId = event.jobId, taskType = event.taskType)
        }
    }

    @EventListener
    suspend fun handlePredictionCompleted(event: PredictionCompletedEvent) {
        TenantContext.withTenant(event.tenantId) { onPredictionCompleted(event) }
    }

    private suspend fun onPredictionCompleted(event: PredictionCompletedEvent) {
        logger.info("[EVENT] Prediction completed: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}")

        // Bookkeeping first, then the notification — but the notification is NOT conditional on it.
        // Both statements below used to sit inline, and their `?: return` guards returned from the
        // whole handler: an unparseable job id or a missing prediction row silently skipped the
        // dispatch, leaving whoever was watching the dashboard on a spinner that never resolved.
        // A row we cannot find is a data problem; the job still finished, and saying so is still
        // true.
        recordCompleted(event)

        dispatchQuietly(event.tenantId) { tenantUuid ->
            PredictionCompleted(
                tenantId = tenantUuid,
                jobId = event.jobId,
                taskType = event.taskType,
                result = event.result
            )
        }
    }

    @EventListener
    suspend fun handlePredictionFailed(event: PredictionFailedEvent) {
        TenantContext.withTenant(event.tenantId) { onPredictionFailed(event) }
    }

    private suspend fun onPredictionFailed(event: PredictionFailedEvent) {
        logger.error("[EVENT] Prediction failed: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}, Error=${event.error}")

        // Bookkeeping first, then the notification — but the notification is NOT conditional on it.
        // Both statements below used to sit inline, and their `?: return` guards returned from the
        // whole handler: an unparseable job id or a missing prediction row silently skipped the
        // dispatch, leaving whoever was watching the dashboard on a spinner that never resolved.
        // A row we cannot find is a data problem; the job still finished, and saying so is still
        // true.
        recordFailed(event)

        dispatchQuietly(event.tenantId) { tenantUuid ->
            PredictionFailed(
                tenantId = tenantUuid,
                jobId = event.jobId,
                taskType = event.taskType,
                error = event.error
            )
        }
    }

    @EventListener
    suspend fun handleHighRiskFarmerDetected(event: HighRiskFarmerDetectedEvent) {
        logger.warn("[ALERT] High Risk Farmer Detected: Farmer=${event.farmerId}, Tenant=${event.tenantId}, RiskScore=${event.riskScore}%")

        // One dispatch reaches both sinks: the dispatcher writes the inbox rows and publishes the
        // live copy from the same event, so the audience is stated once and cannot drift.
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
        // One dispatch reaches both sinks: the dispatcher writes the inbox rows and publishes the
        // live copy from the same event, so the audience is stated once and cannot drift.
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
                        farmerName = event.farmerName,
                        submittedByName = event.submittedByName
                    )
                )

                // The other half: tell the worker who submitted them. Skipped when nobody did —
                // a self-registration has no submitter waiting on an answer.
                //
                // Dispatched inside the same withTenant block because it writes an inbox row too,
                // and RLS refuses that insert without app.tenant_id on the connection. Failing this
                // one must not lose the reviewers' alert, so it is guarded separately: the queue
                // alert is the one that keeps the farmer from being forgotten.
                event.submittedById?.toUuidOrNull()?.let { workerUuid ->
                    runCatching {
                        notificationDispatcher.dispatch(
                            FarmerSubmittedForReview(
                                tenantId = tenantUuid,
                                farmerId = farmerUuid,
                                farmerName = event.farmerName,
                                workerId = workerUuid
                            )
                        )
                    }.onFailure {
                        logger.warn("Could not notify submitter $workerUuid of farmer ${event.farmerId}", it)
                    }
                }
            }
        }.onFailure { logger.error("Inbox dispatch failed for pending review ${event.farmerId}", it) }
    }

    private suspend fun recordStarted(event: PredictionStartedEvent) {

        val predictionId = event.jobId.toUuidOrNull() ?: return
        val prediction = predictionRepository.findById(predictionId) ?: return

        predictionRepository.save(
            prediction.copy(
                status = PredictionStatus.RUNNING.dbValue,
                updatedAt = LocalDateTime.now()
            )
        )
    }

    private suspend fun recordCompleted(event: PredictionCompletedEvent) {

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
    }

    private suspend fun recordFailed(event: PredictionFailedEvent) {

        val predictionId = event.jobId.toUuidOrNull() ?: return
        val prediction = predictionRepository.findById(predictionId) ?: return

        predictionRepository.save(
            prediction.copy(
                status = PredictionStatus.FAILED.dbValue,
                errorMessage = event.error,
                updatedAt = LocalDateTime.now()
            )
        )
    }

    /**
     * Dispatch an event for [rawTenantId], or log and skip if that id is not a UUID.
     *
     * Every handler needs the same three things — parse the tenant, put it on the connection so RLS
     * accepts any write, and never let a notification failure escape into the caller's flow. A
     * thrown exception here would abort the prediction bookkeeping that ran before it.
     */
    private suspend fun dispatchQuietly(rawTenantId: String, build: (UUID) -> NotificationEvent) {
        val tenantUuid = rawTenantId.toUuidOrNull()
        if (tenantUuid == null) {
            logger.warn("[EVENT] Skipping notification: unparseable tenant id '$rawTenantId'")
            return
        }
        runCatching {
            TenantContext.withTenant(rawTenantId) { notificationDispatcher.dispatch(build(tenantUuid)) }
        }.onFailure { logger.error("[EVENT] Notification dispatch failed for tenant $rawTenantId", it) }
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}

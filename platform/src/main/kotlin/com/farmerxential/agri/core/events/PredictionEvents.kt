package com.farmerxential.agri.core.events

import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.ml.impl.FastApiMlClientImpl
import com.farmerxential.agri.infra.websocket.NotificationPayload
import com.farmerxential.agri.infra.websocket.RealtimeNotificationPublisher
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
    /** "drought", "disease", "heat" or "vegetation" — what to send the agent out prepared for. */
    val dominantHazard: String? = null,
    val recommendedAction: String? = null
)

/** Raised when a newly-registered farmer needs admin verification (created PENDING, not auto-approved). */
data class FarmerPendingReviewEvent(
    val farmerId: String,
    val tenantId: String,
    val farmerName: String
)

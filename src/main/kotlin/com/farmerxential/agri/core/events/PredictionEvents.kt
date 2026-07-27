package com.farmerxential.agri.core.events

import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import org.slf4j.LoggerFactory

data class PredictionStartedEvent(val jobId: String, val tenantId: String, val taskType: String)
data class PredictionCompletedEvent(val jobId: String, val tenantId: String, val result: Any)
data class PredictionFailedEvent(val jobId: String, val tenantId: String, val error: String)
data class HighRiskFarmerDetectedEvent(val farmerId: String, val tenantId: String, val riskScore: Double)

@Component
class PredictionEventListener {
    private val logger = LoggerFactory.getLogger(PredictionEventListener::class.java)

    @EventListener
    fun handlePredictionStarted(event: PredictionStartedEvent) {
        logger.info("[EVENT] Prediction started: Job=${event.jobId}, Tenant=${event.tenantId}, Task=${event.taskType}")
    }

    @EventListener
    fun handlePredictionCompleted(event: PredictionCompletedEvent) {
        logger.info("[EVENT] Prediction completed: Job=${event.jobId}, Tenant=${event.tenantId}")
    }

    @EventListener
    fun handlePredictionFailed(event: PredictionFailedEvent) {
        logger.error("[EVENT] Prediction failed: Job=${event.jobId}, Tenant=${event.tenantId}, Error=${event.error}")
    }

    @EventListener
    fun handleHighRiskFarmerDetected(event: HighRiskFarmerDetectedEvent) {
        logger.warn("[ALERT] High Risk Farmer Detected: Farmer=${event.farmerId}, Tenant=${event.tenantId}, RiskScore=${event.riskScore}%")
    }
}

package com.farmerxential.agri.modules.machinelearning.dto.request

/**
 * Risk filter for the farmer assessment history, as half-open ranges over `risk_score_percent`.
 *
 * HIGH starts at 70 because that is [PredictionQueueConsumer]'s HIGH_RISK_THRESHOLD — the score at
 * which the system raises a HighRiskFarmerDetected alert. Filtering "high" must mean the same thing
 * as being alerted about, or the list and the bell disagree about the same farmer.
 *
 * [max] is exclusive so the bands tile without overlap: a 70.0 belongs to HIGH and nothing else.
 */
enum class RiskBand(val min: Double?, val max: Double?) {
    LOW(null, 40.0),
    MEDIUM(40.0, 70.0),
    HIGH(70.0, null),
}

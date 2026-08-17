package com.farmerxential.agri.core.events

data class HighRiskFarmerDetectedEvent(
    val farmerId: String,
    val tenantId: String,
    val riskScore: Double,
    /** "drought", "disease", "heat" or "vegetation" — what to send the agent out prepared for. */
    val dominantHazard: String? = null,
    val recommendedAction: String? = null
)

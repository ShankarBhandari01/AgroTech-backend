package com.farmerxential.agri.core.events

data class PredictionFailedEvent(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val error: String
)

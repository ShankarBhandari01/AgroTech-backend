package com.farmerxential.agri.core.events

data class PredictionStartedEvent(
    val jobId: String,
    val tenantId: String,
    val taskType: String
)

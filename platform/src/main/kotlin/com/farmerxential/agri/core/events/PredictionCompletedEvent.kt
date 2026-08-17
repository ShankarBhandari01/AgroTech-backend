package com.farmerxential.agri.core.events

import com.farmerxential.agri.infra.ml.dto.PythonMlResponse

data class PredictionCompletedEvent(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val result: PythonMlResponse,
    val executionTimeMs: Int
)

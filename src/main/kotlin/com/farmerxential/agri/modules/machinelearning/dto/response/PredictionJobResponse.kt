package com.farmerxential.agri.modules.machinelearning.dto.response

import com.farmerxential.agri.core.enums.PredictionStatus

data class PredictionJobResponse(
    val jobId: String,
    val status: String = PredictionStatus.QUEUED.dbValue
)

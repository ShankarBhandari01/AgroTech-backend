package com.farmerxential.agri.modules.machinelearning.dto.response

data class ColdstartPredictResponse(
    val jobId: String,
    val status: String = "processing",
    val message: String = "Analysis job queued successfully"
)

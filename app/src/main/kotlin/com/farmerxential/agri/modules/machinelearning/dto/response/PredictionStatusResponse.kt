package com.farmerxential.agri.modules.machinelearning.dto.response

import io.r2dbc.postgresql.codec.Json

data class PredictionStatusResponse(
    val jobId: String,
    val status: String,
    val result: Json? = null,
    val errorMessage: String? = null
)

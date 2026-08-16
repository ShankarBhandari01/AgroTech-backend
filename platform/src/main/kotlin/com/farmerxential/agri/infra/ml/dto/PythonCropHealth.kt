package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonCropHealth(
    val score: Double? = null,
    val vigour: Double? = null,
    val moisture: Double? = null,
    val anomaly: Double? = null,
    val status: String? = null
)

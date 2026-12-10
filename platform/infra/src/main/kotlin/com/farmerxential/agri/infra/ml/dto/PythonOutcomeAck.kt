package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonOutcomeAck(
    val outcome_id: Long? = null,
    val field_id: String? = null
)

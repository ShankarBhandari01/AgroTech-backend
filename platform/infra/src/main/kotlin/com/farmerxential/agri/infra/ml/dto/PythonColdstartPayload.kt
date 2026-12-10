package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonInclude

@JsonInclude(JsonInclude.Include.NON_NULL)
data class PythonColdstartPayload(
    val latitude: Double,
    val longitude: Double,
    val state: String? = null,
    val crop_type: String? = null
)

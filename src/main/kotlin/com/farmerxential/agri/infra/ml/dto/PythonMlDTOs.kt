package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude

data class PythonFarmerPayload(
    val farmer_id: String,
    val model_name: String = "farmerXential_powerful_model",
    val model_alias: String = "prod"
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class PythonColdstartPayload(
    val latitude: Double,
    val longitude: Double,
    val state: String? = null,
    val crop_type: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonMlResponse(
    val status: String = "OK",
    val risk_score_percent: Double? = null,
    val disease_type: String? = null,
    val probabilities: Map<String, Double>? = null,
    val top_risk_factors: List<String>? = null,
    val ndvi: Double? = null,
    val yield_forecast: String? = null
)

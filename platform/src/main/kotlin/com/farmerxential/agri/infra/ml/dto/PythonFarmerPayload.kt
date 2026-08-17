package com.farmerxential.agri.infra.ml.dto

data class PythonFarmerPayload(
    val farmer_id: String,
    // Retained for wire compatibility; the service now has one model and ignores these.
    val model_name: String = "farmerXential_powerful_model",
    val model_alias: String = "prod"
)

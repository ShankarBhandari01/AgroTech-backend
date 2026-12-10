package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonInference(
    val risk_level: String? = null,
    /** Replaces the old `disease_type`: which hazard drives this assessment, not an assumed disease. */
    val dominant_hazard: String? = null,
    val probability: Double? = null,
    val primary_drivers: List<String>? = null,
    /** False when no cloud-free satellite scene existed and the assessment is physics-only. */
    val model_contributed: Boolean? = null
)

package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonHazard(
    val drought: Double? = null,
    val disease: Double? = null,
    val heat: Double? = null,
    /** The learned model's contribution, entering as one hazard among several rather than as the score. */
    val vegetation: Double? = null,
    val combined: Double? = null,
    val dominant: String? = null
)

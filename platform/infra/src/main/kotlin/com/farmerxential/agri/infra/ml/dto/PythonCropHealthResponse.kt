package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * `GET /predict/crop-health`. A measured canopy state, not a prediction — deterministic, label-free
 * and available for any coordinate. `available` is false when no cloud-free Sentinel-2 scene exists,
 * in which case `reason` says why rather than the service inventing an index.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonCropHealthResponse(
    val available: Boolean = false,
    val reason: String? = null,
    val crop_health: PythonCropHealth? = null,
    val observed: Map<String, Double>? = null,
    val sensing_date: String? = null,
    /** Which reference distribution the VCI and anomaly sub-scores were computed against. */
    val baseline: Map<String, Any?>? = null
)

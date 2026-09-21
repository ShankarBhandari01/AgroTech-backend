package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonMicroclimate(
    val water_satisfaction_30d: Double? = null,
    val water_deficit_30d_mm: Double? = null,
    val longest_dry_spell_days: Int? = null,
    val rainfall_anomaly_30d_mm: Double? = null,
    val heat_stress_days: Int? = null,
    /** Accumulated blight severity values against the published spray threshold of 18. */
    val cumulative_dsv: Int? = null,
    val spray_threshold_reached: Boolean? = null,
    val gdd_since_onset: Double? = null
)

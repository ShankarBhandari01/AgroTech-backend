package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonMlResponse(
    /** Local-only marker. "OK" for a real response, "FALLBACK" when the circuit breaker answered. */
    val status: String = "OK",
    val field_id: String? = null,
    /** Handle for the ML service's audit row. Send it back on an outcome report. */
    val prediction_id: Long? = null,
    val model_version: String? = null,
    /** "precomputed" (nightly job) or "live" (computed in-request). */
    val feature_source: String? = null,
    val features_computed_at: String? = null,
    val crop_type: String? = null,
    /** Derived from thermal time since the rainy-season onset, not a fixed string. */
    val phenology_stage: String? = null,
    val prediction: Int? = null,
    val priority_label: String? = null,
    val risk_score_percent: Double? = null,
    val probabilities: Map<String, Double>? = null,
    val top_risk_factors: List<String>? = null,
    val inference: PythonInference? = null,
    val risk_assessment: PythonRiskAssessment? = null,
    /** Null when no cloud-free Sentinel-2 scene was available. */
    val crop_health: PythonCropHealth? = null,
    val spatiotemporal_indices: PythonSpectralIndices? = null,
    val microclimate_metrics: PythonMicroclimate? = null,
    val recommended_action: String? = null,
    val created_at: String? = null
) {
    // Convenience accessors so call sites don't reach through three levels of nesting.
    // @get:JsonIgnore keeps them out of the persisted/broadcast JSON — they are views, not fields.

    /** What drives this assessment: "drought", "disease", "heat", "vegetation", or "none". */
    @get:JsonIgnore
    val dominantHazard: String? get() = inference?.dominant_hazard

    @get:JsonIgnore
    val riskLevel: String? get() = inference?.risk_level

    @get:JsonIgnore
    val ndvi: Double? get() = spatiotemporal_indices?.ndvi

    @get:JsonIgnore
    val cropHealthScore: Double? get() = crop_health?.score

    @get:JsonIgnore
    val expectedLossUsd: Double? get() = risk_assessment?.expected_loss_usd

    /**
     * Confidence in this assessment, 0-1. The combined hazard probability, which is a calibrated
     * quantity — unlike `risk_score_percent / 100`, which is a loss *rate* and was being stored in
     * the confidence column because nothing better existed.
     */
    @get:JsonIgnore
    val confidence: Double? get() = inference?.probability
}

package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude

/**
 * Wire DTOs for the FastAPI ML service.
 *
 * Field names stay snake_case to match the Python schemas verbatim — these objects are serialized
 * straight into `farmer_predictions.result` and broadcast over the WebSocket, so renaming them here
 * would change what clients already read.
 *
 * The service now returns a *decomposed* assessment rather than a single opaque score:
 * `Risk = Hazard x Exposure x Vulnerability`. The previous flat DTO read `disease_type` and `ndvi`
 * at the top level, but the service has always returned them nested — so both were silently null on
 * every real response and only ever populated by the local fallbacks. Modelling the nesting fixes
 * that and gives the dashboard the hazard breakdown, the Crop Health Index and the phenology stage,
 * all of which were being discarded by `@JsonIgnoreProperties`.
 */

data class PythonFarmerPayload(
    val farmer_id: String,
    // Retained for wire compatibility; the service now has one model and ignores these.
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

/**
 * What an agent found, sent back to the ML service so a prediction can be scored against reality.
 * `prediction_id` comes from the [PythonMlResponse] of the prediction being evaluated; without it
 * the report is still recorded, it just cannot be attributed to a specific forecast.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PythonOutcomePayload(
    val field_id: String,
    val observed_at: String,
    val outcome_type: String,
    val prediction_id: Long? = null,
    val stress_confirmed: Boolean? = null,
    val diagnosis: String? = null,
    val yield_t_ha: Double? = null,
    val notes: String? = null,
    val reported_by: String? = null
)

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

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonVulnerability(
    val score: Double? = null,
    val coping_capacity: Double? = null,
    /** Named coping gaps — actionable, unlike a bare vulnerability number. */
    val gaps: List<String>? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonRiskAssessment(
    val risk_score: Double? = null,
    val expected_loss_usd: Double? = null,
    val value_at_risk_usd: Double? = null,
    val hazard: PythonHazard? = null,
    val vulnerability: PythonVulnerability? = null
)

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

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonCropHealth(
    val score: Double? = null,
    val vigour: Double? = null,
    val moisture: Double? = null,
    val anomaly: Double? = null,
    val status: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonSpectralIndices(
    val ndvi: Double? = null,
    /** The B08/B11 formula, i.e. NDMI. Kept under this name for wire compatibility. */
    val ndwi: Double? = null,
    val evi: Double? = null,
    val vci: Double? = null,
    val canopy_stress_status: String? = null,
    /** "sentinel-2" or "unavailable". Nothing is synthesised to fill a gap. */
    val source: String? = null,
    val sensing_date: String? = null
)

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

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonOutcomeAck(
    val outcome_id: Long? = null,
    val field_id: String? = null
)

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

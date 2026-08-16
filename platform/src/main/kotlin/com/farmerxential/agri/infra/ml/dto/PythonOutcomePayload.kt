package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonInclude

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

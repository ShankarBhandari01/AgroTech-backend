package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonRiskAssessment(
    val risk_score: Double? = null,
    val expected_loss_usd: Double? = null,
    val value_at_risk_usd: Double? = null,
    val hazard: PythonHazard? = null,
    val vulnerability: PythonVulnerability? = null
)

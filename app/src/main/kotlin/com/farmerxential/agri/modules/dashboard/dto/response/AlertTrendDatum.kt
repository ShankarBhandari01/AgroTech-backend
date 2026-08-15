package com.farmerxential.agri.modules.dashboard.dto.response

/** One weekly bucket of the "Risk & Warning Incident Intelligence" trend, counted by severity. */
data class AlertTrendDatum(
    val date: String,
    val critical: Int,
    val high: Int,
    val medium: Int,
    val low: Int
)

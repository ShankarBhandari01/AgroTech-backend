package com.farmerxential.agri.modules.dashboard.dto.response

data class AlertTrendWeek(val week: String, val critical: Int, val high: Int, val medium: Int, val low: Int)

data class ReportSummary(
    val alertTrendData: List<AlertTrendWeek>,
    val totalInterventions: Int,
    val totalWorkers: Int,
    val completedInterventions: Int,
    val inProgressInterventions: Int
)

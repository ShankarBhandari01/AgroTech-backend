package com.farmerxential.agri.modules.dashboard.dto.response

data class ReportSummary(
    val alertTrendData: List<AlertTrendWeek>,
    val totalInterventions: Int,
    val totalWorkers: Int,
    val completedInterventions: Int,
    val inProgressInterventions: Int
)

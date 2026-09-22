package com.farmerxential.agri.modules.dashboard.dto.response

data class DashboardStats(
    val totalFarmers: Long = 0,
    val activeAlerts: Int = 0,
    val highRiskFarmersCount: Int = 0,
    val averageNdvi: Double = 0.68,
    // Chart series consumed by DashboardChartsSection (InterventionBrief Mix donut + incident trend).
    // camelCase is emitted as-is (no snake_case strategy) to match the frontend field names.
    val interventionTypeData: List<InterventionTypeDatum> = emptyList(),
    val alertTrendData: List<AlertTrendDatum> = emptyList()
)

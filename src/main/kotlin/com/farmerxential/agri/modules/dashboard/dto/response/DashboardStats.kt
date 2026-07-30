package com.farmerxential.agri.modules.dashboard.dto.response

/** One slice of the dashboard "Intervention Mix" donut — a field-action category and its share. */
data class InterventionTypeDatum(
    val name: String,
    val value: Int,      // percentage share of all interventions
    val color: String    // hex, consumed directly by the recharts <Cell fill=…>
)

/** One weekly bucket of the "Risk & Warning Incident Intelligence" trend, counted by severity. */
data class AlertTrendDatum(
    val date: String,
    val critical: Int,
    val high: Int,
    val medium: Int,
    val low: Int
)

data class DashboardStats(
    val totalFarmers: Long = 0,
    val activeAlerts: Int = 0,
    val highRiskFarmersCount: Int = 0,
    val averageNdvi: Double = 0.68,
    // Chart series consumed by DashboardChartsSection (Intervention Mix donut + incident trend).
    // camelCase is emitted as-is (no snake_case strategy) to match the frontend field names.
    val interventionTypeData: List<InterventionTypeDatum> = emptyList(),
    val alertTrendData: List<AlertTrendDatum> = emptyList()
)

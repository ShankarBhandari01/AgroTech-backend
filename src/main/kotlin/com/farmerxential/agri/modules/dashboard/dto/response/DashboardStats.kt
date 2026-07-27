package com.farmerxential.agri.modules.dashboard.dto.response

data class DashboardStats(
    val totalFarmers: Long = 0,
    val activeAlerts: Int = 18,
    val highRiskFarmersCount: Int = 0,
    val averageNdvi: Double = 0.68
)

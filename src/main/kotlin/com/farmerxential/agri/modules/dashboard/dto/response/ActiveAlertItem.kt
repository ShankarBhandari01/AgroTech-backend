package com.farmerxential.agri.modules.dashboard.dto.response

data class ActiveAlertItem(
    val id: String,
    val alertType: String,
    val severity: String,
    val message: String,
    val location: String
)

package com.farmerxential.agri.modules.dashboard.dto.response

data class InterventionTypeDatum(
    val name: String,
    val value: Int,      // percentage share of all interventions
    val color: String    // hex, consumed directly by the recharts <Cell fill=…>
)

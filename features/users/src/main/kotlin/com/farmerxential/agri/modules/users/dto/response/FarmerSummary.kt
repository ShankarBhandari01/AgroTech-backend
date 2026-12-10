package com.farmerxential.agri.modules.users.dto.response

/** Farmer-specific directory summary — present only on rows that have the FARMER role. */
data class FarmerSummary(
    val riskScore: Double,
    val lga: String?,
    val farmCount: Int,
    val verificationStatus: String
)

package com.farmerxential.agri.modules.users.dto.response

import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import java.time.LocalDateTime

data class FarmerProfileDetail(
    val gender: String?,
    val nin: String?,
    val dateOfBirth: LocalDateTime?,
    val householdSize: Int?,
    val dependents: Int?,
    val educationLevel: String?,
    val incomeBand: String?,
    val supportReceived: String?,
    val marketAccess: String?,
    val verificationStatus: String,
    val farms: List<FarmResponse>,
)

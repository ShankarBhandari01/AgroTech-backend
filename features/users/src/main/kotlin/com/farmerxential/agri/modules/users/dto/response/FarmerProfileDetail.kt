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
    /**
     * Why the current status is REJECTED. The status alone tells somebody they were turned down
     * without telling them what to fix, which is the whole point of asking.
     */
    val rejectionReason: String? = null,
    val farms: List<FarmResponse>,
)

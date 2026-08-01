package com.farmerxential.agri.modules.users.farmers.dto.request

import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import jakarta.validation.constraints.PositiveOrZero

/**
 * Create/update payload for a farmer. Person-level fields stay here; all land-plot fields moved into
 * the nested [farms] array (1:N) — each element is one plot, with optional id for edits. A create
 * with two entries in [farms] registers two plots at once ("Add Another Farm" in the UI).
 */
data class UpdateFarmerProfileRequest(
    val profilePicture: String? = null,
    val nin: String? = null,
    val gender: String? = null,
    @field:PositiveOrZero(message = "Household size must be zero or positive")
    val householdSize: Int? = null,
    @field:PositiveOrZero(message = "Dependents must be zero or positive")
    val dependents: Int? = null,
    val educationLevel: String? = null,
    val incomeBand: String? = null,
    val supportReceived: String? = null,
    val marketAccess: String? = null,
    val distanceToMarket: Double? = null,
    val verificationStatus: String? = null,
    val dateOfBirth: String? = null,
    val farms: List<FarmRequest>? = null
)

package com.farmerxential.agri.modules.farmers.dto.request

import jakarta.validation.constraints.PositiveOrZero

data class UpdateFarmerProfileRequest(
    val location: String? = null,
    val farmSize: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val profilePicture: String? = null,
    val nin: String? = null,
    val gender: String? = null,
    @field:PositiveOrZero(message = "Household size must be zero or positive")
    val householdSize: Int? = null,
    @field:PositiveOrZero(message = "Dependents must be zero or positive")
    val dependents: Int? = null,
    val educationLevel: String? = null,
    val landTenure: String? = null,
    val farmPhoto: String? = null,
    val incomeBand: String? = null,
    val supportReceived: String? = null,
    val marketAccess: String? = null,
    val distanceToMarket: Double? = null
)

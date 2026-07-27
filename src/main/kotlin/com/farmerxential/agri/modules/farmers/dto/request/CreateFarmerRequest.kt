package com.farmerxential.agri.modules.farmers.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size

data class CreateFarmerProfileRequest(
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

data class CreateFarmerRequest(
    @field:NotBlank(message = "First name is required")
    val firstName: String,

    @field:NotBlank(message = "Last name is required")
    val lastName: String,

    @field:NotBlank(message = "Email is required")
    @field:Email(message = "Email must be a valid address")
    val email: String,

    @field:NotBlank(message = "Phone is required")
    val phone: String,

    val address: String? = null,

    @field:NotBlank(message = "Password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val password: String,

    @field:Valid
    val profile: CreateFarmerProfileRequest = CreateFarmerProfileRequest()
)

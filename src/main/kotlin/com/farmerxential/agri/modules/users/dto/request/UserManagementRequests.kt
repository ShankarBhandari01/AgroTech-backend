package com.farmerxential.agri.modules.users.dto.request

import jakarta.validation.constraints.NotBlank
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerProfileRequest

data class UpdateUserRequest(
    val firstName: String? = null,
    val lastName: String? = null,
    val phone: String? = null,
    val address: String? = null,
    @field:jakarta.validation.Valid val userProfile: UpdateFarmerProfileRequest? = null
)

data class UpdateUserStatusRequest(@field:NotBlank(message = "Status is required") val status: String)

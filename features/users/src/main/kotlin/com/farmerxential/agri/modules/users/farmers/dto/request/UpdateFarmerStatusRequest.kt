package com.farmerxential.agri.modules.users.farmers.dto.request

import jakarta.validation.constraints.NotBlank

data class UpdateFarmerStatusRequest(
    @field:NotBlank(message = "Status is required")
    val status: String,
    val reason: String? = null
)

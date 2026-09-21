package com.farmerxential.agri.modules.crops.dto.request

import jakarta.validation.constraints.NotBlank

data class UpdateCropRequest(
    @field:NotBlank(message = "Name is required")
    val name: String
)

package com.farmerxential.agri.modules.specialties.dto.request

import jakarta.validation.constraints.NotBlank

data class CreateSpecialtyRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,
    val description: String? = null
)

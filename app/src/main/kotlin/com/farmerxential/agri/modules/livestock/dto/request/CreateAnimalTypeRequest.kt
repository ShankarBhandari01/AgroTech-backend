package com.farmerxential.agri.modules.livestock.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import java.math.BigDecimal

data class CreateAnimalTypeRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,

    /** Tropical livestock units per head. 1 TLU is a 250 kg animal — cattle 0.7, poultry 0.01. */
    @field:NotNull(message = "A TLU factor is required")
    val tluFactor: BigDecimal
)

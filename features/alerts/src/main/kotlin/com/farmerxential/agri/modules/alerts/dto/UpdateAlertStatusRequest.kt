package com.farmerxential.agri.modules.alerts.dto

import jakarta.validation.constraints.NotBlank

data class UpdateAlertStatusRequest(
    @field:NotBlank val status: String
)

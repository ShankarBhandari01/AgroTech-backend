package com.farmerxential.agri.modules.alerts.dto

import com.farmerxential.agri.modules.alerts.domain.model.Alert
import jakarta.validation.constraints.NotBlank
import java.util.UUID

fun Alert.toResponse(): AlertResponse = AlertResponse.fromDomain(this)
data class CreateAlertRequest(
    val regionId: UUID? = null,
    val level: String = "medium",
    @field:NotBlank val type: String,
    @field:NotBlank val title: String,
    val description: String? = null,
    val affectedFarmers: Int = 0,
    val affectedHectares: Double = 0.0,
    val crop: String? = null,
    val expiresAt: String? = null,
    val assignedTo: UUID? = null,
    val riskScore: Double = 0.0
)

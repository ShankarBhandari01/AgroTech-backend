package com.farmerxential.agri.modules.audit.dto.request

import jakarta.validation.constraints.NotBlank
import java.util.UUID

data class CreateAuditLogRequest(
    val userId: UUID? = null,

    @field:NotBlank(message = "Action is required")
    val action: String,

    @field:NotBlank(message = "Resource is required")
    val resource: String,

    val featureKey: String? = null,
    val resourceId: String? = null,
    val status: String = "SUCCESS",
    val details: String? = null,
    val ipAddress: String? = null,
    val userAgent: String? = null,
    val actionType: String? = null,
    val entityType: String? = null,
    val entityLabel: String? = null,
    val changes: String? = null,
    val deviceType: String? = null,
    val osName: String? = null,
    val browserName: String? = null,
    val geoCountry: String? = null,
    val geoRegion: String? = null,
    val geoCity: String? = null
)

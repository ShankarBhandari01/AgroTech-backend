package com.farmerxential.agri.modules.tenant.dto.request

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min

data class UpdateTenantSettingsRequest(
    val organizationName: String? = null,

    @field:Email(message = "Support email must be a valid address")
    val supportEmail: String? = null,

    @field:Min(value = 0, message = "Min risk score must be between 0 and 100")
    @field:Max(value = 100, message = "Min risk score must be between 0 and 100")
    val minRiskScore: Int? = null,

    val smsAlertsEnabled: Boolean? = null,
    val require2Fa: Boolean? = null
)

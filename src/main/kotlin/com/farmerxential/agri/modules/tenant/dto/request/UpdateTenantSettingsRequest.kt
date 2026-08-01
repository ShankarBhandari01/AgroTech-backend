package com.farmerxential.agri.modules.tenant.dto.request

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min

/**
 * Every field is nullable so the PATCH is a partial update — only the keys the client sends are
 * applied, the rest are left untouched (see [com.farmerxential.agri.modules.tenant.domain.usecase.TenantSettingsServiceImpl.updateSettings]).
 * These names mirror [com.farmerxential.agri.modules.tenant.domain.model.TenantSettings] one-for-one
 * so the whole Settings screen round-trips; previously only 5 fields were accepted here and the
 * rest (timezone, thresholds, notification/integration toggles, ...) were silently dropped.
 */
data class UpdateTenantSettingsRequest(
    // Organization
    val organizationName: String? = null,

    @field:Email(message = "Support email must be a valid address")
    val supportEmail: String? = null,

    val timezone: String? = null,

    // Alert thresholds
    @field:Min(value = 0, message = "Min risk score must be between 0 and 100")
    @field:Max(value = 100, message = "Min risk score must be between 0 and 100")
    val minRiskScore: Int? = null,

    val ndviDroughtThreshold: Double? = null,
    val rainfallDeficitThreshold: Double? = null,
    val pestPressureAlertLevel: Double? = null,
    val autoEscalateAfterHrs: Int? = null,

    // Notifications
    val smsAlertsEnabled: Boolean? = null,
    val emailDigestEnabled: Boolean? = null,
    val criticalPushEnabled: Boolean? = null,
    val weeklyReportEnabled: Boolean? = null,
    val ccAlertEmails: String? = null,

    // Security
    val require2Fa: Boolean? = null,
    val sessionTimeoutMins: Int? = null,
    val auditLoggingEnabled: Boolean? = null,

    // Integrations
    val primarySatelliteProvider: String? = null,
    val icpacWeatherApiEnabled: Boolean? = null,
    val iotSensorNetworkEnabled: Boolean? = null,
    val koboCollectWebhookEnabled: Boolean? = null,

    // Farmer verification
    val autoApproveFarmers: Boolean? = null,

    @field:Min(value = 0, message = "High risk threshold must be between 0 and 100")
    @field:Max(value = 100, message = "High risk threshold must be between 0 and 100")
    val highRiskThreshold: Int? = null
)

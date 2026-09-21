package com.farmerxential.agri.modules.tenant.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class TenantSettings(
    val id: UUID? = null,
    val tenantId: UUID,
    val organizationName: String = "Acme AgriTech Corp",
    val supportEmail: String = "support@example.com",
    val timezone: String = "UTC",
    val minRiskScore: Int = 45,
    val ndviDroughtThreshold: Double = 0.35,
    val rainfallDeficitThreshold: Double = 25.0,
    val pestPressureAlertLevel: Double = 0.60,
    val autoEscalateAfterHrs: Int = 24,
    val smsAlertsEnabled: Boolean = true,
    val emailDigestEnabled: Boolean = true,
    val criticalPushEnabled: Boolean = true,
    val weeklyReportEnabled: Boolean = true,
    val require2Fa: Boolean = false,
    val sessionTimeoutMins: Int = 60,
    val ccAlertEmails: String = "",
    val auditLoggingEnabled: Boolean = true,
    val primarySatelliteProvider: String = "Sentinel-2",
    val icpacWeatherApiEnabled: Boolean = true,
    val iotSensorNetworkEnabled: Boolean = false,
    val koboCollectWebhookEnabled: Boolean = false,
    val autoApproveFarmers: Boolean = false,
    val highRiskThreshold: Int = 70,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)

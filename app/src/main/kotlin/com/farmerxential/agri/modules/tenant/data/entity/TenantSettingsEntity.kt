package com.farmerxential.agri.modules.tenant.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("tenant_settings")
data class TenantSettingsEntity(
    @Id
    val id: UUID? = null,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("organization_name")
    val organizationName: String = "Acme AgriTech Corp",

    @Column("support_email")
    val supportEmail: String = "support@example.com",

    @Column("timezone")
    val timezone: String = "UTC",

    @Column("min_risk_score")
    val minRiskScore: Int = 45,

    @Column("ndvi_drought_threshold")
    val ndviDroughtThreshold: Double = 0.35,

    @Column("rainfall_deficit_threshold")
    val rainfallDeficitThreshold: Double = 25.0,

    @Column("pest_pressure_alert_level")
    val pestPressureAlertLevel: Double = 0.60,

    @Column("auto_escalate_after_hrs")
    val autoEscalateAfterHrs: Int = 24,

    @Column("sms_alerts_enabled")
    val smsAlertsEnabled: Boolean = true,

    @Column("email_digest_enabled")
    val emailDigestEnabled: Boolean = true,

    @Column("critical_push_enabled")
    val criticalPushEnabled: Boolean = true,

    @Column("weekly_report_enabled")
    val weeklyReportEnabled: Boolean = true,

    @Column("require_2fa")
    val require2Fa: Boolean = false,

    @Column("session_timeout_mins")
    val sessionTimeoutMins: Int = 60,

    @Column("cc_alert_emails")
    val ccAlertEmails: String = "",

    @Column("audit_logging_enabled")
    val auditLoggingEnabled: Boolean = true,

    @Column("primary_satellite_provider")
    val primarySatelliteProvider: String = "Sentinel-2",

    @Column("icpac_weather_api_enabled")
    val icpacWeatherApiEnabled: Boolean = true,

    @Column("iot_sensor_network_enabled")
    val iotSensorNetworkEnabled: Boolean = false,

    @Column("kobo_collect_webhook_enabled")
    val koboCollectWebhookEnabled: Boolean = false,

    @Column("auto_approve_farmers")
    val autoApproveFarmers: Boolean = false,

    @Column("high_risk_threshold")
    val highRiskThreshold: Int = 70,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)

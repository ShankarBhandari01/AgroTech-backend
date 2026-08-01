package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantSettingsRequest
import org.springframework.stereotype.Service
import java.time.LocalDateTime

interface TenantSettingsService {
    suspend fun getSettings(tenantIdStr: String): TenantSettings
    suspend fun updateSettings(tenantIdStr: String, request: UpdateTenantSettingsRequest): TenantSettings
}

/** Split out of the former DashboardService — tenant settings are a tenant concern, not a dashboard-widget concern. */
@Service
class TenantSettingsServiceImpl(
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val tenantResolver: TenantResolver
) : TenantSettingsService {

    override suspend fun getSettings(tenantIdStr: String): TenantSettings {
        val tenantUuid = resolveTenantOrThrow(tenantIdStr)
        val existing = tenantSettingsRepository.findByTenantId(tenantUuid)

        return existing ?: tenantSettingsRepository.save(
            TenantSettings(tenantId = tenantUuid)
        )
    }

    override suspend fun updateSettings(
        tenantIdStr: String,
        request: UpdateTenantSettingsRequest
    ): TenantSettings {
        val tenantUuid = resolveTenantOrThrow(tenantIdStr)
        val existing = tenantSettingsRepository.findByTenantId(tenantUuid)
            ?: TenantSettings(tenantId = tenantUuid)

        val updated = existing.copy(
            organizationName = request.organizationName ?: existing.organizationName,
            supportEmail = request.supportEmail ?: existing.supportEmail,
            timezone = request.timezone ?: existing.timezone,
            minRiskScore = request.minRiskScore ?: existing.minRiskScore,
            ndviDroughtThreshold = request.ndviDroughtThreshold ?: existing.ndviDroughtThreshold,
            rainfallDeficitThreshold = request.rainfallDeficitThreshold ?: existing.rainfallDeficitThreshold,
            pestPressureAlertLevel = request.pestPressureAlertLevel ?: existing.pestPressureAlertLevel,
            autoEscalateAfterHrs = request.autoEscalateAfterHrs ?: existing.autoEscalateAfterHrs,
            smsAlertsEnabled = request.smsAlertsEnabled ?: existing.smsAlertsEnabled,
            emailDigestEnabled = request.emailDigestEnabled ?: existing.emailDigestEnabled,
            criticalPushEnabled = request.criticalPushEnabled ?: existing.criticalPushEnabled,
            weeklyReportEnabled = request.weeklyReportEnabled ?: existing.weeklyReportEnabled,
            ccAlertEmails = request.ccAlertEmails ?: existing.ccAlertEmails,
            require2Fa = request.require2Fa ?: existing.require2Fa,
            sessionTimeoutMins = request.sessionTimeoutMins ?: existing.sessionTimeoutMins,
            auditLoggingEnabled = request.auditLoggingEnabled ?: existing.auditLoggingEnabled,
            primarySatelliteProvider = request.primarySatelliteProvider ?: existing.primarySatelliteProvider,
            icpacWeatherApiEnabled = request.icpacWeatherApiEnabled ?: existing.icpacWeatherApiEnabled,
            iotSensorNetworkEnabled = request.iotSensorNetworkEnabled ?: existing.iotSensorNetworkEnabled,
            koboCollectWebhookEnabled = request.koboCollectWebhookEnabled ?: existing.koboCollectWebhookEnabled,
            autoApproveFarmers = request.autoApproveFarmers ?: existing.autoApproveFarmers,
            highRiskThreshold = request.highRiskThreshold ?: existing.highRiskThreshold,
            updatedAt = LocalDateTime.now()
        )

        return tenantSettingsRepository.save(updated)
    }

    private suspend fun resolveTenantOrThrow(tenantIdStr: String) =
        tenantResolver.resolve(tenantIdStr)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdStr")
}

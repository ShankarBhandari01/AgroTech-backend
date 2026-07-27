package com.farmerxential.agri.modules.tenant.data.repository

import com.farmerxential.agri.modules.tenant.data.entity.TenantSettingsEntity
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class TenantSettingsRepositoryAdapter(
    private val repository: TenantSettingsR2dbcRepository
) : TenantSettingsRepositoryPort {

    override suspend fun findByTenantId(tenantId: UUID): TenantSettings? = repository.findByTenantId(tenantId)?.toDomain()

    override suspend fun save(settings: TenantSettings): TenantSettings = repository.save(settings.toEntity()).toDomain()

    override suspend fun deleteByTenantId(tenantId: UUID) = repository.deleteByTenantId(tenantId)

    private fun TenantSettingsEntity.toDomain() = TenantSettings(
        id = id, tenantId = tenantId, organizationName = organizationName, supportEmail = supportEmail, timezone = timezone,
        minRiskScore = minRiskScore, ndviDroughtThreshold = ndviDroughtThreshold, rainfallDeficitThreshold = rainfallDeficitThreshold,
        pestPressureAlertLevel = pestPressureAlertLevel, autoEscalateAfterHrs = autoEscalateAfterHrs, smsAlertsEnabled = smsAlertsEnabled,
        emailDigestEnabled = emailDigestEnabled, criticalPushEnabled = criticalPushEnabled, weeklyReportEnabled = weeklyReportEnabled,
        require2Fa = require2Fa, sessionTimeoutMins = sessionTimeoutMins, ccAlertEmails = ccAlertEmails,
        auditLoggingEnabled = auditLoggingEnabled, primarySatelliteProvider = primarySatelliteProvider,
        icpacWeatherApiEnabled = icpacWeatherApiEnabled, iotSensorNetworkEnabled = iotSensorNetworkEnabled,
        koboCollectWebhookEnabled = koboCollectWebhookEnabled, autoApproveFarmers = autoApproveFarmers,
        highRiskThreshold = highRiskThreshold, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun TenantSettings.toEntity() = TenantSettingsEntity(
        id = id, tenantId = tenantId, organizationName = organizationName, supportEmail = supportEmail, timezone = timezone,
        minRiskScore = minRiskScore, ndviDroughtThreshold = ndviDroughtThreshold, rainfallDeficitThreshold = rainfallDeficitThreshold,
        pestPressureAlertLevel = pestPressureAlertLevel, autoEscalateAfterHrs = autoEscalateAfterHrs, smsAlertsEnabled = smsAlertsEnabled,
        emailDigestEnabled = emailDigestEnabled, criticalPushEnabled = criticalPushEnabled, weeklyReportEnabled = weeklyReportEnabled,
        require2Fa = require2Fa, sessionTimeoutMins = sessionTimeoutMins, ccAlertEmails = ccAlertEmails,
        auditLoggingEnabled = auditLoggingEnabled, primarySatelliteProvider = primarySatelliteProvider,
        icpacWeatherApiEnabled = icpacWeatherApiEnabled, iotSensorNetworkEnabled = iotSensorNetworkEnabled,
        koboCollectWebhookEnabled = koboCollectWebhookEnabled, autoApproveFarmers = autoApproveFarmers,
        highRiskThreshold = highRiskThreshold, createdAt = createdAt, updatedAt = updatedAt
    )
}

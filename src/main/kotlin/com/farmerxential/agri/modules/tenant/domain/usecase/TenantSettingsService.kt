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
            minRiskScore = request.minRiskScore ?: existing.minRiskScore,
            smsAlertsEnabled = request.smsAlertsEnabled ?: existing.smsAlertsEnabled,
            require2Fa = request.require2Fa ?: existing.require2Fa,
            updatedAt = LocalDateTime.now()
        )

        return tenantSettingsRepository.save(updated)
    }

    private suspend fun resolveTenantOrThrow(tenantIdStr: String) =
        tenantResolver.resolve(tenantIdStr)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdStr")
}

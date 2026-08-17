package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.alerts.domain.port.AlertRepositoryPort
import com.farmerxential.agri.modules.dashboard.dto.response.ActiveAlertItem
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component

/**
 * Active/acknowledged alerts for the tenant, read from the real `alerts` table (V10) and mapped to
 * the frontend Alert shape. Replaces the previous two hardcoded demo items that didn't match the
 * frontend contract and so never rendered.
 */
@Component
class AdminDashboardActiveAlertsUseCase(
    private val alertRepository: AlertRepositoryPort,
    private val tenantResolver: TenantResolver
) {
    suspend fun execute(tenantId: String): List<ActiveAlertItem> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyList()
        return alertRepository.findActiveForTenant(tenantUuid).toList().map { a ->
            ActiveAlertItem(
                id = a.id.toString(),
                regionId = a.regionId?.toString(),
                regionName = a.regionName,
                level = a.level,
                type = a.type,
                title = a.title,
                description = a.description,
                affectedFarmers = a.affectedFarmers,
                affectedHectares = a.affectedHectares,
                crop = a.crop,
                issuedAt = a.issuedAt.toString(),
                expiresAt = a.expiresAt?.toString(),
                status = a.status,
                assignedTo = a.assignedTo?.toString(),
                riskScore = a.riskScore
            )
        }
    }
}

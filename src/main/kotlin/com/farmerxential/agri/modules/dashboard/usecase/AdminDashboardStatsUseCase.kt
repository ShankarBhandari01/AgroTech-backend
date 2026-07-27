package com.farmerxential.agri.modules.dashboard.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.dashboard.dto.response.DashboardStats
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import org.springframework.stereotype.Component

@Component
class AdminDashboardStatsUseCase(
    private val farmerRepository: FarmerRepositoryPort,
    private val predictionRepository: FarmerPredictionRepositoryPort,
    private val tenantResolver: TenantResolver
) {
    suspend fun execute(tenantId: String): DashboardStats {
        val tenantUuid = tenantResolver.resolve(tenantId)
        val totalFarmers = tenantUuid?.let { farmerRepository.countByTenantId(it) } ?: 0L
        val highRiskFarmersCount = tenantUuid?.let {
            farmerRepository.countHighRiskByTenant(it, HIGH_RISK_VULNERABILITY_THRESHOLD)
        } ?: 0L
        // No dedicated NDVI store yet; average prediction confidence is the closest real proxy.
        val averageConfidence = tenantUuid?.let {
            predictionRepository.averageConfidenceByTenant(it)
        } ?: DEFAULT_AVERAGE_NDVI

        return DashboardStats(
            totalFarmers = totalFarmers,
            activeAlerts = STATIC_ACTIVE_ALERTS_DEMO_COUNT,
            highRiskFarmersCount = highRiskFarmersCount.toInt(),
            averageNdvi = averageConfidence
        )
    }

    companion object {
        private const val HIGH_RISK_VULNERABILITY_THRESHOLD = 0.7
        private const val DEFAULT_AVERAGE_NDVI = 0.68
        // No alerts table exists yet (matches Nest, which also hardcodes this figure from static demo constants).
        private const val STATIC_ACTIVE_ALERTS_DEMO_COUNT = 18
    }
}

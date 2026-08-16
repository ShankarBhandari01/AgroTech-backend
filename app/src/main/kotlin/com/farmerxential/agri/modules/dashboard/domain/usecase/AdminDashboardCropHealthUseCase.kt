package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.crops.domain.port.CropHealthRepositoryPort
import com.farmerxential.agri.modules.dashboard.dto.response.CropHealthMetrics
import com.farmerxential.agri.modules.dashboard.dto.response.CropHealthRegionItem
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component

@Component
class AdminDashboardCropHealthUseCase(
    private val cropHealthRepository: CropHealthRepositoryPort,
    private val tenantResolver: TenantResolver
) {
    suspend fun execute(tenantId: String): CropHealthMetrics {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return CropHealthMetrics()

        // Single region-level read now backs both the per-region list the dashboard renders and the
        // tenant-wide aggregate (previously a second query that only summed NDVI).
        val rows = cropHealthRepository.findRegionCropHealthForTenant(tenantUuid).toList()
        if (rows.isEmpty()) return CropHealthMetrics()

        val averageNdvi = rows.sumOf { it.ndviScore } / rows.size

        return CropHealthMetrics(
            overallStatus = describeStatus(averageNdvi),
            ndviScore = averageNdvi,
            cropHealth = rows.map { row ->
                CropHealthRegionItem(
                    regionId = row.regionId.toString(),
                    regionName = row.regionName,
                    crop = row.crop,
                    stage = row.stage,
                    ndviScore = row.ndviScore,
                    pestPressure = row.pestPressure,
                    diseaseIncidence = row.diseaseIncidence,
                    yieldForecastPct = row.yieldForecastPct
                )
            }
        )
    }

    private fun describeStatus(ndvi: Double): String = when {
        ndvi >= 0.6 -> "Healthy"
        ndvi >= 0.4 -> "Moderate"
        else -> "Poor"
    }
}

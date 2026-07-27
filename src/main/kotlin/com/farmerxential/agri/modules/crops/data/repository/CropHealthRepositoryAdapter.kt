package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.modules.crops.data.entity.CropHealthEntity
import com.farmerxential.agri.modules.crops.domain.model.CropHealth
import com.farmerxential.agri.modules.crops.domain.model.RegionCropHealth
import com.farmerxential.agri.modules.crops.domain.port.CropHealthRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CropHealthRepositoryAdapter(
    private val repository: CropHealthR2dbcRepository
) : CropHealthRepositoryPort {

    override fun findAllByRegionId(regionId: UUID): Flow<CropHealth> = repository.findAllByRegionId(regionId).map { it.toDomain() }

    override fun findAllForTenantRegions(tenantId: UUID): Flow<CropHealth> =
        repository.findAllForTenantRegions(tenantId).map { it.toDomain() }

    override fun findRegionCropHealthForTenant(tenantId: UUID): Flow<RegionCropHealth> =
        repository.findRegionCropHealthForTenant(tenantId).map { row ->
            RegionCropHealth(
                regionId = row.regionId,
                regionName = row.regionName,
                crop = row.cropName,
                stage = row.stage,
                ndviScore = row.ndviScore.toDouble(),
                pestPressure = row.pestPressure.toDouble(),
                diseaseIncidence = row.diseaseIncidence.toDouble(),
                yieldForecastPct = row.yieldForecastPct.toDouble()
            )
        }

    private fun CropHealthEntity.toDomain() = CropHealth(
        id = id, regionId = regionId, cropId = cropId, ndviScore = ndviScore, pestPressure = pestPressure,
        diseaseIncidence = diseaseIncidence, yieldForecastPct = yieldForecastPct, stage = stage,
        createdAt = createdAt, updatedAt = updatedAt
    )
}

package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.contracts.crops.CropHealthReader
import com.farmerxential.agri.contracts.crops.RegionCropHealthRow
import com.farmerxential.agri.modules.crops.domain.port.CropHealthRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CropHealthReaderAdapter(private val cropHealth: CropHealthRepositoryPort) : CropHealthReader {
    override fun findRegionCropHealthForTenant(tenantId: UUID): Flow<RegionCropHealthRow> =
        cropHealth.findRegionCropHealthForTenant(tenantId).map {
            RegionCropHealthRow(
                it.regionId, it.regionName, it.crop, it.stage,
                it.ndviScore, it.pestPressure, it.diseaseIncidence, it.yieldForecastPct,
            )
        }
}

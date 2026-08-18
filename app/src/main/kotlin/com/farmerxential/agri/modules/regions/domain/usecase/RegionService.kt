package com.farmerxential.agri.modules.regions.domain.usecase

import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import java.util.UUID

interface RegionService {
    suspend fun getAllRegions(): List<Region>
    suspend fun createRegion(request: CreateRegionRequest): Region
    suspend fun updateRegion(id: UUID, request: UpdateRegionRequest): Region
    suspend fun deleteRegion(id: UUID)
}

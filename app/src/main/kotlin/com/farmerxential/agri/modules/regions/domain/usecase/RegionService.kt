package com.farmerxential.agri.modules.regions.domain.usecase

import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface RegionService {
    fun getAllRegions(): Flow<Region>
    suspend fun createRegion(request: CreateRegionRequest): Region
    suspend fun updateRegion(id: UUID, request: UpdateRegionRequest): Region
    suspend fun deleteRegion(id: UUID)
}

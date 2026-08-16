package com.farmerxential.agri.modules.crops.domain.port

import com.farmerxential.agri.modules.crops.domain.model.CropHealth
import com.farmerxential.agri.modules.crops.domain.model.RegionCropHealth
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface CropHealthRepositoryPort {
    fun findAllByRegionId(regionId: UUID): Flow<CropHealth>
    fun findAllForTenantRegions(tenantId: UUID): Flow<CropHealth>

    /** Region-level crop-health rows (with region/crop names) for the tenant's regions. */
    fun findRegionCropHealthForTenant(tenantId: UUID): Flow<RegionCropHealth>
}

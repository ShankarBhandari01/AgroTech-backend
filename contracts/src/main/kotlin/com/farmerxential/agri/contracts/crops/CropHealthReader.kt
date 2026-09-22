package com.farmerxential.agri.contracts.crops

import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** Region-level crop health for a tenant, for features that only report on it. */
interface CropHealthReader {
    fun findRegionCropHealthForTenant(tenantId: UUID): Flow<RegionCropHealthRow>
}

package com.farmerxential.agri.modules.users.farms.domain.usecase

import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import java.util.UUID

interface FarmService {
    /** All plots for a farmer, ordered oldest-first, as response DTOs. */
    suspend fun listFarmsForFarmer(farmerProfileId: UUID): List<FarmResponse>

    /**
     * Persist the nested `farms` array from a create/update farmer payload. Each [FarmRequest] with
     * an id updates that plot; each without an id inserts a new one. Omitted plots are left intact
     * (no implicit deletion) — removing a plot is a separate, explicit action.
     */
    suspend fun saveFarmsForFarmer(farmerProfileId: UUID, tenantId: UUID, farms: List<FarmRequest>): List<Farm>
}

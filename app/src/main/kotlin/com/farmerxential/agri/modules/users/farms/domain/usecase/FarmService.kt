package com.farmerxential.agri.modules.users.farms.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.farmerxential.agri.modules.users.farms.dto.response.ProductionUnitRow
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

    // ---- the admin production-unit workspace ---------------------------------------------------
    //
    // Read and mutate ONE unit at a time, across the whole tenant. There is deliberately no create:
    // farms.farmer_profile_id is NOT NULL, so a unit without a farmer is not a state the schema can
    // hold — new units are added by registering or editing their farmer.

    suspend fun listProductionUnits(
        tenantId: UUID,
        type: String?,
        state: String?,
        lga: String?,
        search: String?,
        page: Int,
        limit: Int
    ): PagedResponse<ProductionUnitRow>

    /** One unit with its children, or 404 — including when it belongs to another tenant. */
    suspend fun getProductionUnit(tenantId: UUID, id: UUID): FarmResponse

    suspend fun updateProductionUnit(tenantId: UUID, id: UUID, request: FarmRequest): FarmResponse

    suspend fun deleteProductionUnit(tenantId: UUID, id: UUID)
}

package com.farmerxential.agri.modules.users.farmers.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface FarmerService {
    suspend fun getRankedFarmers(tenantIdStr: String, page: Int = 1, limit: Int = 10): Flow<Farmer>
    suspend fun getRankedFarmersPaginated(
        tenantIdStr: String,
        page: Int = 1,
        limit: Int = 10,
        lga: String? = null,
        verificationStatus: String? = null,
        minRiskScore: Double? = null,
        createdBy: UUID? = null
    ): PagedResponse<RankedFarmerResponse>
    
    suspend fun getFarmerByUserId(userId: UUID): Farmer
    /**
     * Records the review decision. Telling the worker who submitted the farmer is deliberately NOT
     * part of this — see NotifyFarmerReviewOutcomeUseCase for why it cannot be.
     */
    suspend fun updateVerificationStatus(farmerId: UUID, request: UpdateFarmerStatusRequest): Farmer
}

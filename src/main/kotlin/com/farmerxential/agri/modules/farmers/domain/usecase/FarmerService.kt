package com.farmerxential.agri.modules.farmers.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface FarmerService {
    suspend fun getRankedFarmers(tenantIdStr: String, page: Int = 1, limit: Int = 10): Flow<Farmer>
    suspend fun getRankedFarmersPaginated(tenantIdStr: String, page: Int = 1, limit: Int = 10): PagedResponse<Farmer>
    suspend fun getFarmerByUserId(userId: UUID): Farmer
    suspend fun createFarmer(tenantIdHeader: String, request: CreateFarmerRequest): Farmer
    suspend fun createFarmers(tenantIdHeader: String, requests: List<CreateFarmerRequest>): List<Farmer>
    suspend fun updateFarmerProfile(userId: UUID, request: UpdateFarmerProfileRequest): Farmer
    suspend fun deleteFarmer(userId: UUID)
    suspend fun updateVerificationStatus(farmerId: UUID, request: UpdateFarmerStatusRequest): Farmer
}

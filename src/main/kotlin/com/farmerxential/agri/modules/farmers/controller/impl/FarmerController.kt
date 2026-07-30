package com.farmerxential.agri.modules.farmers.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.farmers.controller.FarmerApi
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class FarmerController(
    private val farmerService: FarmerService
) : FarmerApi {

    override suspend fun getRankedFarmers(
        @CurrentTenant tenantId: String,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): Flow<Farmer> {
        return farmerService.getRankedFarmers(tenantId, page, limit)
    }

    override suspend fun getRankedFarmersPaginated(
        @CurrentTenant tenantId: String,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): ApiResponse<PagedResponse<Farmer>> {
        val result = farmerService.getRankedFarmersPaginated(tenantId, page, limit)
        return ApiResponse(
            success = true,
            message = "Ranked farmers retrieved successfully",
            data = result
        )
    }

    override suspend fun getFarmerByUserId(@PathVariable userId: UUID): ApiResponse<Farmer> {
        val farmer = farmerService.getFarmerByUserId(userId)
        return ApiResponse(
            success = true,
            message = "Farmer profile retrieved",
            data = farmer
        )
    }

    override suspend fun createFarmer(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateFarmerRequest
    ): ApiResponse<Farmer> {
        val created = farmerService.createFarmer(tenantId, request)
        return ApiResponse(
            success = true,
            message = "Farmer onboarding submitted successfully",
            data = created
        )
    }

    override suspend fun createFarmers(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody requests: List<CreateFarmerRequest>
    ): ApiResponse<List<Farmer>> {
        val createdList = farmerService.createFarmers(tenantId, requests)
        return ApiResponse(
            success = true,
            message = "${createdList.size} farmers onboarded successfully",
            data = createdList
        )
    }

    override suspend fun updateFarmer(
        @PathVariable userId: UUID,
        @Valid @RequestBody request: UpdateFarmerProfileRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateFarmerProfile(userId, request)
        return ApiResponse(
            success = true,
            message = "Farmer profile updated",
            data = updated
        )
    }

    override suspend fun deleteFarmer(@PathVariable userId: UUID): ApiResponse<Boolean> {
        farmerService.deleteFarmer(userId)
        return ApiResponse(
            success = true,
            message = "Farmer profile deleted",
            data = true
        )
    }

    override suspend fun updateStatus(
        @PathVariable farmerId: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(farmerId, request)
        return ApiResponse(
            success = true,
            message = "Farmer status updated to ${updated.verificationStatus}",
            data = updated
        )
    }
}

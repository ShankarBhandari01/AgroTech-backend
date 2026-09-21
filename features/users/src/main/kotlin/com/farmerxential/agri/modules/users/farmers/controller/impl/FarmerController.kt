package com.farmerxential.agri.modules.users.farmers.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.farmers.controller.FarmerApi
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerReviewService
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.users.farmers.domain.usecase.NotifyFarmerReviewOutcomeUseCase
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class FarmerController(
    private val farmerService: FarmerService,
    private val farmerReviewService: FarmerReviewService,
    private val notifyFarmerReviewOutcome: NotifyFarmerReviewOutcomeUseCase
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
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) lga: String?,
        @RequestParam(required = false) verificationStatus: String?,
        @RequestParam(required = false) minRiskScore: Double?,
        @RequestParam(required = false) createdBy: UUID?
    ): ApiResponse<PagedResponse<RankedFarmerResponse>> {
        val result = farmerService.getRankedFarmersPaginated(
            tenantId,
            page,
            limit,
            lga,
            verificationStatus,
            minRiskScore,
            createdBy
        )
        return ApiResponse(
            success = true,
            message = "Ranked farmers retrieved successfully",
            data = result
        )
    }

    override suspend fun listMyReviewRequests(
        user: CurrentUser,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<FarmerReviewRequest>> {
        // user.userId, never a request parameter: making the submitter addressable is how one
        // worker ends up reading another's queue.
        val result = farmerReviewService.listSubmissions(user.userId, status, page, limit)
        return ApiResponse(success = true, "Review requests retrieved", result)
    }

    override suspend fun getFarmerByUserId(@PathVariable userId: UUID): ApiResponse<Farmer> {
        val farmer = farmerService.getFarmerByUserId(userId)
        return ApiResponse(success = true, "Farmer retrieved", farmer)
    }

    override suspend fun updateStatus(
        @PathVariable farmerId: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(farmerId, request)
        // Here, not inside updateVerificationStatus: that method is @Transactional, and the worker
        // must not be told about a decision a rollback could still undo. By this line it is committed.
        notifyFarmerReviewOutcome.execute(farmerId)
        return ApiResponse(success = true, "Farmer verification status updated", updated)
    }
}

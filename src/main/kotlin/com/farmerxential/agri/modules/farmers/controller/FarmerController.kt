package com.farmerxential.agri.modules.farmers.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerRequest
import com.farmerxential.agri.modules.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/farmers")
class FarmerController(
    private val farmerService: FarmerService
) {

    @GetMapping
    suspend fun getRankedFarmers(
        @CurrentTenant tenantId: String,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): Flow<Farmer> {
        return farmerService.getRankedFarmers(tenantId, page, limit)
    }

    @GetMapping("/pagination")
    suspend fun getRankedFarmersPaginated(
        @CurrentTenant tenantId: String,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): ApiResponse<PagedResponse<Farmer>> {
        val result = farmerService.getRankedFarmersPaginated(tenantId, page, limit)
        return ApiResponse(success = true, message = "Farmers fetched successfully", data = result)
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createFarmer(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateFarmerRequest
    ): ApiResponse<Farmer> {
        val created = farmerService.createFarmer(tenantId, request)
        return ApiResponse(success = true, message = "Farmer created successfully", data = created)
    }

    // Mirrors Nest's POST /farmers/all (createFarmersList) — bulk, parallel farmer creation via
    // the exact same per-farmer path as the single-create endpoint above. @Valid on a List<T>
    // parameter validates every element, matching the single-create endpoint's validation.
    @PostMapping("/all")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createFarmers(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody requests: List<CreateFarmerRequest>
    ): ApiResponse<List<Farmer>> {
        val created = farmerService.createFarmers(tenantId, requests)
        return ApiResponse(success = true, message = "Farmers created successfully", data = created)
    }

    @GetMapping("/{userId}")
    suspend fun getFarmerByUserId(@PathVariable userId: UUID): ApiResponse<Farmer> {
        val farmer = farmerService.getFarmerByUserId(userId)
        return ApiResponse(
            success = true,
            message = "Farmer profile retrieved",
            data = farmer
        )
    }

    @PutMapping("/{userId}")
    suspend fun updateFarmer(
        @PathVariable userId: UUID,
        @Valid @RequestBody request: UpdateFarmerProfileRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateFarmerProfile(userId, request)
        return ApiResponse(success = true, message = "Farmer updated successfully", data = updated)
    }

    @DeleteMapping("/{userId}")
    suspend fun deleteFarmer(@PathVariable userId: UUID): ApiResponse<Boolean> {
        farmerService.deleteFarmer(userId)
        return ApiResponse(success = true, message = "Farmer deleted successfully", data = true)
    }

    @PatchMapping("/{farmerId}/status")
    suspend fun updateStatus(
        @PathVariable farmerId: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(farmerId, request)
        return ApiResponse(
            success = true,
            message = "Farmer verification status updated",
            data = updated
        )
    }
}

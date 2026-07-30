package com.farmerxential.agri.modules.farmers.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Farmers", description = "Farmer profile management, ranking, and verification status operations")
@RequestMapping("/farmers")
interface FarmerApi {

    @Operation(summary = "Get ranked farmers for tenant")
    @GetMapping
    @PreAuthorize(Authz.FARMERS_READ)
    @ResponseStatus(HttpStatus.OK)
    suspend fun getRankedFarmers(
        @CurrentTenant tenantId: String,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): Flow<Farmer>

    @Operation(summary = "Get ranked farmers with pagination metadata")
    @GetMapping("/pagination")
    @PreAuthorize(Authz.FARMERS_READ)
    @ResponseStatus(HttpStatus.OK)
    suspend fun getRankedFarmersPaginated(
        @CurrentTenant tenantId: String,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): ApiResponse<PagedResponse<Farmer>>

    @Operation(summary = "Register a new farmer profile")
    @PostMapping
    @PreAuthorize(Authz.FARMERS_MANAGE)
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createFarmer(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateFarmerRequest
    ): ApiResponse<Farmer>

    @Operation(summary = "Bulk register farmer profiles")
    @PostMapping("/all")
    @PreAuthorize(Authz.FARMERS_MANAGE)
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createFarmers(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody requests: List<CreateFarmerRequest>
    ): ApiResponse<List<Farmer>>

    @Operation(summary = "Get farmer by user ID")
    @GetMapping("/{userId}")
    @PreAuthorize(Authz.FARMERS_READ)
    suspend fun getFarmerByUserId(@PathVariable userId: UUID): ApiResponse<Farmer>

    @Operation(summary = "Update farmer profile")
    @PutMapping("/{userId}")
    @PreAuthorize(Authz.FARMERS_MANAGE)
    suspend fun updateFarmer(
        @PathVariable userId: UUID,
        @Valid @RequestBody request: UpdateFarmerProfileRequest
    ): ApiResponse<Farmer>

    @Operation(summary = "Delete farmer profile")
    @DeleteMapping("/{userId}")
    @PreAuthorize(Authz.FARMERS_MANAGE)
    suspend fun deleteFarmer(@PathVariable userId: UUID): ApiResponse<Boolean>

    @Operation(summary = "Update farmer verification status")
    @PatchMapping("/{farmerId}/status")
    @PreAuthorize(Authz.FARMERS_MANAGE)
    suspend fun updateStatus(
        @PathVariable farmerId: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer>
}

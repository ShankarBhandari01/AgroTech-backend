package com.farmerxential.agri.modules.users.farmers.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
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
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) lga: String? = null,
        @RequestParam(required = false) verificationStatus: String? = null,
        @RequestParam(required = false) minRiskScore: Double? = null,
        @RequestParam(required = false) createdBy: UUID? = null
    ): ApiResponse<PagedResponse<RankedFarmerResponse>>

    @Operation(
        summary = "List the farmers the caller submitted for verification",
        description = "Always the CALLER's own submissions — there is no parameter to read another " +
            "worker's queue. Reviewers see the whole pending queue through " +
            "GET /farmers/pagination?verificationStatus=PENDING instead."
    )
    // Mapped before /{userId} on purpose: "review-requests" would otherwise be parsed as a userId
    // and 400 on the UUID conversion.
    @GetMapping("/review-requests")
    // FARMERS_CREATE, not FARMERS_READ: the people who need this are the ones who can register a
    // farmer, and it exposes nothing beyond what they submitted themselves.
    @PreAuthorize(Authz.FARMERS_CREATE)
    @ResponseStatus(HttpStatus.OK)
    suspend fun listMyReviewRequests(
        user: CurrentUser,
        @RequestParam(required = false) status: String? = null,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<FarmerReviewRequest>>

    @Operation(summary = "Get farmer by user ID")
    @GetMapping("/{userId}")
    @PreAuthorize(Authz.FARMERS_READ)
    suspend fun getFarmerByUserId(@PathVariable userId: UUID): ApiResponse<Farmer>

    @Operation(summary = "Update farmer verification status")
    @PatchMapping("/{farmerId}/status")
    @PreAuthorize(Authz.FARMERS_MANAGE)
    suspend fun updateStatus(
        @PathVariable farmerId: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer>
}

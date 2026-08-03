package com.farmerxential.agri.modules.users.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import com.farmerxential.agri.modules.users.dto.response.UserDetailResponse
import com.farmerxential.agri.modules.users.dto.response.UserStatsResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Users & Admin Dashboard", description = "User administration, role assignment, and farmer verification review operations")
@RequestMapping("/admin-dashboard")
interface UsersApi {

    @Operation(summary = "Get paginated user list")
    @GetMapping("/users")
    @PreAuthorize(Authz.USERS_DIRECTORY_READ)
    suspend fun getAllUsers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) role: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) sortBy: String?,
        @RequestParam(required = false) minRisk: Double?,
        @RequestParam(required = false) verificationStatus: String?,
        authentication: Authentication
    ): ApiResponse<PagedResponse<AdminUserResponse>>

    @Operation(summary = "Tenant-wide directory counts for the admin stat cards")
    @GetMapping("/users/stats")
    @PreAuthorize(Authz.USERS_READ)
    suspend fun getUserStats(
        @CurrentTenant tenantId: String
    ): ApiResponse<UserStatsResponse>

    @Operation(summary = "Get user details by ID")
    @GetMapping("/users/{id}")
    @PreAuthorize(Authz.USERS_READ)
    suspend fun getUserById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<User>

    @Operation(summary = "Get full user detail (identity + all role profiles + farms) for editing")
    @GetMapping("/users/{id}/detail")
    @PreAuthorize(Authz.USERS_DIRECTORY_READ)
    suspend fun getUserDetail(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        authentication: Authentication
    ): ApiResponse<UserDetailResponse>

    @Operation(summary = "Create user")
    @PostMapping("/users")
    @PreAuthorize( Authz.FARMERS_CREATE)
    suspend fun createUser(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: RegisterUserRequest<*>,
        authentication: Authentication
    ): ApiResponse<User>

    @Operation(summary = "Update user details")
    @PatchMapping("/users/{id}")
    @PreAuthorize(Authz.FARMERS_UPDATE)
    suspend fun updateUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest,
        authentication: Authentication
    ): ApiResponse<User>

    @Operation(summary = "Update user account status")
    @PatchMapping("/users/{id}/status")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun updateUserStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserStatusRequest
    ): ApiResponse<User>

    @Operation(summary = "Delete user account")
    @DeleteMapping("/users/{id}")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun deleteUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<Nothing>


    @Operation(summary = "Review farmer verification status")
    @PatchMapping("/farmers/{id}/review")
    @PreAuthorize(Authz.FARMERS_REVIEW)
    suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer>
}

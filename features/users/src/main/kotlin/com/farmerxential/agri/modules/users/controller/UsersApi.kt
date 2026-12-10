package com.farmerxential.agri.modules.users.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.dto.request.ResetUserPasswordRequest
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
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Users & Admin Dashboard", description = "User administration, role assignment, and farmer verification review operations")
@RequestMapping("/admin-dashboard")
interface UsersApi {

    @Operation(summary = "Get paginated user list")
    @GetMapping("/users")
    @PreAuthorize(Authz.USERS_DIRECTORY_READ)
    suspend fun getAllUsers(
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) role: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) sortBy: String?,
        @RequestParam(required = false) minRisk: Double?,
        @RequestParam(required = false) verificationStatus: String?,
        user: CurrentUser
    ): ApiResponse<PagedResponse<AdminUserResponse>>

    @Operation(summary = "Tenant-wide directory counts for the admin stat cards")
    @GetMapping("/users/stats")
    @PreAuthorize(Authz.USERS_READ)
    suspend fun getUserStats(
        user: CurrentUser
    ): ApiResponse<UserStatsResponse>

    @Operation(summary = "Get user details by ID")
    @GetMapping("/users/{id}")
    @PreAuthorize(Authz.USERS_READ)
    suspend fun getUserById(
        @PathVariable id: UUID,
        user: CurrentUser
    ): ApiResponse<User>

    @Operation(summary = "Get full user detail (identity + all role profiles + farms) for editing")
    @GetMapping("/users/{id}/detail")
    @PreAuthorize(Authz.USERS_DIRECTORY_READ)
    suspend fun getUserDetail(
        @PathVariable id: UUID,
        user: CurrentUser
    ): ApiResponse<UserDetailResponse>

    @Operation(
        summary = "Create user",
        description = "Send a fresh Idempotency-Key per attempt: a retry then returns the user the " +
            "first attempt created rather than creating a second one. Pass draftId to submit a saved " +
            "registration draft, which is deleted in the same transaction."
    )
    @PostMapping("/users")
    @PreAuthorize( Authz.FARMERS_CREATE)
    suspend fun createUser(
        @Valid @RequestBody request: RegisterUserRequest<*>,
        user: CurrentUser,
        @RequestParam(required = false) draftId: UUID?,
        @RequestHeader(value = "Idempotency-Key", required = false) idempotencyKey: String?
    ): ApiResponse<User>

    @Operation(summary = "Update user details")
    @PatchMapping("/users/{id}")
    @PreAuthorize(Authz.FARMERS_UPDATE)
    suspend fun updateUser(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest,
        user: CurrentUser
    ): ApiResponse<User>

    @Operation(summary = "Update user account status")
    @PatchMapping("/users/{id}/status")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun updateUserStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserStatusRequest,
        user: CurrentUser
    ): ApiResponse<User>


    @Operation(summary = "Re-issue a user's activation invite, invalidating any earlier link")
    @PostMapping("/users/{id}/resend-invite")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun resendInvite(@PathVariable id: UUID, user: CurrentUser): ApiResponse<Nothing>

    @Operation(summary = "Reset a user's password (admin), revoking their active sessions")
    @PatchMapping("/users/{id}/password")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun resetUserPassword(
        @PathVariable id: UUID,
        @Valid @RequestBody request: ResetUserPasswordRequest,
        user: CurrentUser
    ): ApiResponse<Nothing>

    @Operation(summary = "Delete user account")
    @DeleteMapping("/users/{id}")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun deleteUser(
        @PathVariable id: UUID,
        user: CurrentUser
    ): ApiResponse<Nothing>


    @Operation(summary = "Review farmer verification status")
    @PatchMapping("/farmers/{id}/review")
    @PreAuthorize(Authz.FARMERS_REVIEW)
    suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer>
}

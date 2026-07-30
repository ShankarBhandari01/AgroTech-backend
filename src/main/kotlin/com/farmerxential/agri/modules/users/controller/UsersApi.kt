package com.farmerxential.agri.modules.users.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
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
    @PreAuthorize(Authz.USERS_READ)
    suspend fun getAllUsers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?
    ): ApiResponse<PagedResponse<User>>

    @Operation(summary = "Get user details by ID")
    @GetMapping("/users/{id}")
    @PreAuthorize(Authz.USERS_READ)
    suspend fun getUserById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<User>

    @Operation(summary = "Create user account")
    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun createUser(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: RegisterUserRequest<*>
    ): ApiResponse<User>

    @Operation(summary = "Update user details")
    @PatchMapping("/users/{id}")
    @PreAuthorize(Authz.USERS_MANAGE)
    suspend fun updateUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest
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

    @Operation(summary = "Get admin ranked farmers overview")
    @GetMapping("/farmers/ranked")
    @PreAuthorize(Authz.FARMERS_READ)
    suspend fun getRankedFarmers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) lga: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false, name = "isHighRisk") isHighRisk: Boolean?
    ): ApiResponse<PagedResponse<Farmer>>

    @Operation(summary = "Review farmer verification status")
    @PatchMapping("/farmers/{id}/review")
    @PreAuthorize(Authz.FARMERS_REVIEW)
    suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer>
}

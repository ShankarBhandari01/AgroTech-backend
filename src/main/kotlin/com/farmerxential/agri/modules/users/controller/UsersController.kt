package com.farmerxential.agri.modules.users.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * Mounted at /admin-dashboard to match Nest's UsersController — which, despite the name, also
 * owns the admin-side ranked-farmers view and farmer-review action (they live in the same file
 * in Nest, both under /admin-dashboard, so this mirrors that grouping rather than splitting it
 * further).
 *
 * Every route below carries its own explicit @PreAuthorize combining the existing role check with
 * a permission check (see PermissionChecker) — mirrors Nest's per-route @Roles()+@Permissions()
 * pairing (RolesGuard AND PermissionsGuard, both must pass). Spring only honors one @PreAuthorize
 * per method (a method-level annotation fully overrides the class-level one, it doesn't AND with
 * it), so the role list is repeated on each method rather than left at the class level.
 */
@RestController
@RequestMapping("/admin-dashboard")
class UsersController(
    private val usersService: UsersService,
    private val farmerService: FarmerService
) {

    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:read')")
    suspend fun getAllUsers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?
    ): ApiResponse<PagedResponse<User>> {
        val result = usersService.getAllUsersPaginated(tenantId, status, page, limit, search)
        return ApiResponse(success = true, message = "Users retrieved successfully.", data = result)
    }

    @GetMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:read')")
    suspend fun getUserById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<User> {
        val user = usersService.getUserById(tenantId, id)
        return ApiResponse(success = true, message = "User retrieved successfully.", data = user)
    }

    @PostMapping("/users")
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:manage')")
    suspend fun createUser(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: RegisterUserRequest<*>
    ): ApiResponse<User> {
        val user = usersService.createUser(tenantId, request)
        return ApiResponse(success = true, message = "User created successfully.", data = user)
    }

    @PatchMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:manage')")
    suspend fun updateUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest
    ): ApiResponse<User> {
        val updated = usersService.updateUser(tenantId, id, request)
        return ApiResponse(success = true, message = "User updated successfully.", data = updated)
    }

    @PatchMapping("/users/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:manage')")
    suspend fun updateUserStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserStatusRequest
    ): ApiResponse<User> {
        val updated = usersService.updateUserStatus(tenantId, id, request)
        return ApiResponse(success = true, message = "User status updated successfully.", data = updated)
    }

    @DeleteMapping("/users/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:manage')")
    suspend fun deleteUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<Nothing> {
        usersService.deleteUser(tenantId, id)
        return ApiResponse(success = true, message = "User deleted successfully.")
    }

    @GetMapping("/farmers/ranked")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','EXTENSION_WORKER','OFFICE_USER','OWNER') and @permissionChecker.hasAny(authentication, 'farmers:read')")
    suspend fun getRankedFarmers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) lga: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false, name = "isHighRisk") isHighRisk: Boolean?
    ): ApiResponse<PagedResponse<Farmer>> {
        val result = usersService.getRankedFarmersAdmin(tenantId, lga, status, page, limit, isHighRisk ?: false)
        return ApiResponse(success = true, message = "Ranked farmers retrieved successfully.", data = result)
    }

    @PatchMapping("/farmers/{id}/review")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'farmers:review')")
    suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val result = farmerService.updateVerificationStatus(id, request)
        return ApiResponse(
            success = true,
            message = "Farmer ${request.status.lowercase()} successfully.",
            data = result
        )
    }
}

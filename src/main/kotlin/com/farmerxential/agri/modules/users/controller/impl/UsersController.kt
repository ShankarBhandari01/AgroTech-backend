package com.farmerxential.agri.modules.users.controller.impl

import com.farmerxential.agri.core.aspect.Trace
import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.controller.UsersApi
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import com.farmerxential.agri.modules.users.dto.response.UserDetailResponse
import com.farmerxential.agri.modules.users.dto.response.UserStatsResponse
import com.farmerxential.agri.core.security.PermissionChecker
import jakarta.validation.Valid
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class UsersController(
    private val usersService: UsersService,
    private val registerUserUseCase: RegisterUserUseCase,
    private val farmerService: FarmerService,
    private val permissionChecker: PermissionChecker
) : UsersApi {

    override suspend fun getAllUsers(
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
    ): ApiResponse<PagedResponse<AdminUserResponse>> {
        // A caller who only holds farmers:read (no users:read) may see ONLY farmers, and only the ones
        // they created — enforced server-side so switching the `role` filter to OFFICE_USER/ADMIN/etc.
        // (or "all") can never leak non-farmer users. Privileged (users:read/manage) callers are unrestricted.
        //
        // Privilege is decided by PERMISSION, not role name, so a brand-new custom role granted users:read
        // is treated as privileged with no code change; the admin-role check is only an OR safety net.
        val hasUsersRead = permissionChecker.hasAny(authentication, "users:read", "users:manage").awaitSingle()
        val isBuiltInAdmin = authentication.authorities.any { it.authority in setOf("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "ROLE_OWNER") }
        val privileged = hasUsersRead || isBuiltInAdmin
        val effectiveRole = if (privileged) role else RoleEnum.FARMER.name
        val scopeCreatedBy: UUID? =
            if (privileged) null else runCatching { UUID.fromString(authentication.name) }.getOrNull()

        val result = usersService.getAllUsersPaginated(
            tenantId, status, effectiveRole, page, limit, search, sortBy, minRisk, scopeCreatedBy, verificationStatus,
        )
        return ApiResponse(success = true, message = "Users fetched successfully.", data = result)
    }

    override suspend fun getUserStats(
        @CurrentTenant tenantId: String
    ): ApiResponse<UserStatsResponse> {
        val stats = usersService.getUserStats(tenantId)
        return ApiResponse(success = true, message = "User stats fetched successfully.", data = stats)
    }

    override suspend fun getUserById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<User> {
        val user = usersService.getUserById(tenantId, id)
        return ApiResponse(success = true, message = "User fetched successfully.", data = user)
    }

    override suspend fun getUserDetail(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        authentication: Authentication
    ): ApiResponse<UserDetailResponse> {
        // Same scope as the list: a non-privileged (farmers:read-only) caller may open ONLY a user they
        // registered. Non-admins can only ever create FARMER users (see createUser guard), so a
        // createdBy match implies the target is one of their farmers — no non-farmer/other-creator leak.
        val privileged = permissionChecker.hasAny(authentication, "users:read", "users:manage").awaitSingle() ||
            authentication.authorities.any { it.authority in setOf("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "ROLE_OWNER") }
        if (!privileged) {
            val callerId = runCatching { UUID.fromString(authentication.name) }.getOrNull()
            val target = usersService.getUserById(tenantId, id)
            if (callerId == null || target.createdBy != callerId) {
                throw org.springframework.security.access.AccessDeniedException(
                    "You can only view farmers you registered."
                )
            }
        }
        val detail = usersService.getUserDetail(tenantId, id)
        return ApiResponse(success = true, message = "User detail fetched successfully.", data = detail)
    }

    override suspend fun createUser(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: RegisterUserRequest<*>,
        authentication: Authentication
    ): ApiResponse<User> {
        // Permission-driven create-role policy (no privilege escalation): a caller may only assign roles
        // their permissions allow —
        //   farmers:create/manage -> FARMER
        //   users:create          -> EXTENSION_WORKER, OFFICE_USER (operational staff)
        //   users:manage / admin role -> ANY role (incl. ADMIN/SUPER_ADMIN/OWNER)
        // Anything beyond the allowed set is 403.
        val isAdmin = isPrivilegedActor(authentication) ||
            permissionChecker.hasAny(authentication, "users:manage").awaitSingle()
        if (!isAdmin) {
            val allowed = mutableSetOf<String>()
            if (permissionChecker.hasAny(authentication, "farmers:create", "farmers:manage").awaitSingle()) {
                allowed.add(RoleEnum.FARMER.name)
            }
            if (permissionChecker.hasAny(authentication, "users:create").awaitSingle()) {
                allowed.add(RoleEnum.EXTENSION_WORKER.name)
                allowed.add(RoleEnum.OFFICE_USER.name)
            }
            val requested = request.roles.map { it.uppercase() }.toSet()
            val disallowed = requested - allowed
            if (disallowed.isNotEmpty()) {
                throw org.springframework.security.access.AccessDeniedException(
                    "You may create: ${allowed.joinToString(", ").ifEmpty { "no roles" }}. Not permitted: ${disallowed.joinToString(", ")}."
                )
            }
        }
        @Suppress("UNCHECKED_CAST")
        val requestToUse = if (request.createdBy == null) {
            (request as RegisterUserRequest<Any>).copy(createdBy = authentication.name)
        } else {
            request
        }
        val user = registerUserUseCase.execute(requestToUse, tenantId)
        return ApiResponse(success = true, message = "User created successfully.", data = user)
    }

    /** True when the actor holds an administrative role (may assign any role). */
    private fun isPrivilegedActor(authentication: Authentication): Boolean =
        authentication.authorities.any { it.authority in setOf("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "ROLE_OWNER") }

    override suspend fun updateUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest,
        authentication: Authentication
    ): ApiResponse<User> {
        // Scoped edit: a non-privileged caller (farmers:update only, e.g. an extension worker) may edit
        // ONLY a user they registered — same createdBy scope as the read path. Non-admins can only ever
        // create FARMER users, so a createdBy match means it's one of their farmers. Role escalation on
        // the payload is separately blocked by the service's role-reconciliation guard.
        val privileged = permissionChecker.hasAny(authentication, "users:update", "users:manage").awaitSingle() ||
            authentication.authorities.any { it.authority in setOf("ROLE_ADMIN", "ROLE_SUPER_ADMIN", "ROLE_OWNER") }
        if (!privileged) {
            val callerId = runCatching { UUID.fromString(authentication.name) }.getOrNull()
            val target = usersService.getUserById(tenantId, id)
            if (callerId == null || target.createdBy != callerId) {
                throw org.springframework.security.access.AccessDeniedException("You can only edit farmers you registered.")
            }
        }
        val updatedUser = usersService.updateUser(tenantId, id, request, authentication)
        return ApiResponse(success = true, message = "User updated successfully.", data = updatedUser)
    }

    override suspend fun updateUserStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserStatusRequest
    ): ApiResponse<User> {
        val user = usersService.updateUserStatus(tenantId, id, request)
        return ApiResponse(success = true, message = "User status updated to ${request.status}.", data = user)
    }

    override suspend fun deleteUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<Nothing> {
        usersService.deleteUser(tenantId, id)
        return ApiResponse(success = true, message = "User deleted successfully.")
    }

    override suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(id, request)
        return ApiResponse(success = true, message = "Farmer status reviewed successfully.", data = updated)
    }
}

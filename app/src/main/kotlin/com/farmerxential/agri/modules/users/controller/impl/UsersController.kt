package com.farmerxential.agri.modules.users.controller.impl

import com.farmerxential.agri.core.aspect.Trace
import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.controller.UsersApi
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import com.farmerxential.agri.modules.users.dto.request.ResetUserPasswordRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import com.farmerxential.agri.modules.users.dto.response.UserDetailResponse
import com.farmerxential.agri.modules.users.dto.response.UserStatsResponse
import com.farmerxential.agri.core.security.PermissionChecker
import jakarta.validation.Valid
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class UsersController(
    private val usersService: UsersService,
    private val registerUserUseCase: RegisterUserUseCase,
    private val farmerService: FarmerService,
    private val permissionChecker: PermissionChecker
) : UsersApi {

    private val logger = org.slf4j.LoggerFactory.getLogger(UsersController::class.java)

    override suspend fun getAllUsers(
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) role: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) sortBy: String?,
        @RequestParam(required = false) minRisk: Double?,
        @RequestParam(required = false) verificationStatus: String?,
        user: CurrentUser
    ): ApiResponse<PagedResponse<AdminUserResponse>> {
        // A caller who only holds farmers:read (no users:read) may see ONLY farmers, and only the ones
        // they created — enforced server-side so switching the `role` filter to OFFICE_USER/ADMIN/etc.
        // (or "all") can never leak non-farmer users. Privileged (users:read/manage) callers are unrestricted.
        //
        // Privilege is decided by PERMISSION, not role name, so a brand-new custom role granted users:read
        // is treated as privileged with no code change; the admin-role check is only an OR safety net.
        val privileged = permissionChecker.hasAny(user, "users:read", "users:manage") || user.isAdminRole()
        val effectiveRole = if (privileged) role else RoleEnum.FARMER.name
        val scopeCreatedBy: UUID? = if (privileged) null else user.userId

        val result = usersService.getAllUsersPaginated(
            user.tenantId, status, effectiveRole, page, limit, search, sortBy, minRisk, scopeCreatedBy, verificationStatus,
        )
        return ApiResponse(success = true, message = "Users fetched successfully.", data = result)
    }

    override suspend fun getUserStats(user: CurrentUser): ApiResponse<UserStatsResponse> {
        val stats = usersService.getUserStats(user.tenantId)
        return ApiResponse(success = true, message = "User stats fetched successfully.", data = stats)
    }

    override suspend fun getUserById(
        @PathVariable id: UUID,
        user: CurrentUser
    ): ApiResponse<User> {
        val target = usersService.getUserById(user.tenantId, id)
        return ApiResponse(success = true, message = "User fetched successfully.", data = target)
    }

    override suspend fun getUserDetail(
        @PathVariable id: UUID,
        user: CurrentUser
    ): ApiResponse<UserDetailResponse> {
        // Same scope as the list: a non-privileged (farmers:read-only) caller may open ONLY a user they
        // registered. Non-admins can only ever create FARMER users (see createUser guard), so a
        // createdBy match implies the target is one of their farmers — no non-farmer/other-creator leak.
        val privileged = permissionChecker.hasAny(user, "users:read", "users:manage") || user.isAdminRole()
        if (!privileged) {
            val target = usersService.getUserById(user.tenantId, id)
            if (target.createdBy != user.userId) {
                throw org.springframework.security.access.AccessDeniedException(
                    "You can only view farmers you registered."
                )
            }
        }
        val detail = usersService.getUserDetail(user.tenantId, id)
        return ApiResponse(success = true, message = "User detail fetched successfully.", data = detail)
    }

    override suspend fun createUser(
        @Valid @RequestBody request: RegisterUserRequest<*>,
        user: CurrentUser,
        @RequestParam(required = false) draftId: UUID?,
        @RequestHeader(value = "Idempotency-Key", required = false) idempotencyKey: String?
    ): ApiResponse<User> {
        // Permission-driven create-role policy (no privilege escalation): a caller may only assign roles
        // their permissions allow —
        //   farmers:create/manage -> FARMER
        //   users:create          -> EXTENSION_WORKER, OFFICE_USER (operational staff)
        //   users:manage / admin role -> ANY role (incl. ADMIN/SUPER_ADMIN/OWNER)
        // Anything beyond the allowed set is 403.
        val isAdmin = user.isAdminRole() || permissionChecker.hasAny(user, "users:manage")
        if (!isAdmin) {
            val allowed = mutableSetOf<String>()
            if (permissionChecker.hasAny(user, "farmers:create", "farmers:manage")) {
                allowed.add(RoleEnum.FARMER.name)
            }
            if (permissionChecker.hasAny(user, "users:create")) {
                allowed.add(RoleEnum.EXTENSION_WORKER.name)
                allowed.add(RoleEnum.OFFICE_USER.name)
            }
            val requested = request.roles.map { it.uppercase() }.toSet()
            val disallowed = requested - allowed
            if (disallowed.isNotEmpty()) {
                throw AccessDeniedException(
                    "You may create: ${
                        allowed.joinToString(", ").ifEmpty { "no roles" }
                    }. Not permitted: ${disallowed.joinToString(", ")}."
                )
            }
        }
        @Suppress("UNCHECKED_CAST")
        val requestToUse = if (request.createdBy == null) {
            (request as RegisterUserRequest<Any>).copy(createdBy = user.userId.toString())
        } else {
            request
        }
        // Through the service, not registerUserUseCase directly: the service is what issues the
        // activation invite after the (transactional) create commits. Calling the use case here
        // bypassed that entirely and no invite was ever sent.
        val created = usersService.createUser(
            tenantIdHeader = user.tenantId,
            request = requestToUse,
            draftId = draftId,
            // The submitter, from the token — never the body. Both guards are scoped to the person
            // who owns the draft and the key, so a spoofable owner would defeat them.
            ownerId = user.userId,
            idempotencyKey = idempotencyKey
        )
        return ApiResponse(success = true, message = "User created successfully.", data = created)
    }

    override suspend fun updateUser(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest,
        user: CurrentUser
    ): ApiResponse<User> {
        // Scoped edit: a non-privileged caller (farmers:update only, e.g. an extension worker) may edit
        // ONLY a user they registered — same createdBy scope as the read path. Non-admins can only ever
        // create FARMER users, so a createdBy match means it's one of their farmers. Role escalation on
        // the payload is separately blocked by the service's role-reconciliation guard.
        val privileged = permissionChecker.hasAny(user, "users:update", "users:manage") || user.isAdminRole()
        if (!privileged) {
            val target = usersService.getUserById(user.tenantId, id)
            if (target.createdBy != user.userId) {
                throw AccessDeniedException("You can only edit farmers you registered.")
            }
        }
        val updatedUser = usersService.updateUser(user.tenantId, id, request, user)
        return ApiResponse(success = true, message = "User updated successfully.", data = updatedUser)
    }

    override suspend fun resendInvite(@PathVariable id: UUID, user: CurrentUser): ApiResponse<Nothing> {
        usersService.resendInvite(user.tenantId, id)
        return ApiResponse(success = true, message = "A new activation link has been sent. Any earlier link no longer works.")
    }

    override suspend fun updateUserStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserStatusRequest,
        user: CurrentUser
    ): ApiResponse<User> {
        val updated = usersService.updateUserStatus(user.tenantId, id, request)
        return ApiResponse(success = true, message = "User status updated to ${request.status}.", data = updated)
    }

    override suspend fun resetUserPassword(
        @PathVariable id: UUID,
        @Valid @RequestBody request: ResetUserPasswordRequest,
        user: CurrentUser
    ): ApiResponse<Nothing> {
        usersService.resetUserPassword(user.tenantId, id, request)
        return ApiResponse(success = true, message = "Password reset successfully. The user's active sessions were revoked.")
    }

    override suspend fun deleteUser(
        @PathVariable id: UUID,
        user: CurrentUser
    ): ApiResponse<Nothing> {
        usersService.deleteUser(user.tenantId, id, user)
        return ApiResponse(success = true, message = "User deleted successfully.")
    }

    private val adminRoles = setOf("ADMIN", "SUPER_ADMIN", "OWNER")
    private fun CurrentUser.isAdminRole(): Boolean = roles.any { it in adminRoles }

    override suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(id, request)

        // PHASE 2: send the activation invite here, when the farmer is approved — that is the moment
        // they are first allowed in, and the flow is identical to staff (usersService.resendInvite
        // with the farmer's own tenant). Deliberately NOT wired yet: there is no farmer portal to
        // sign in to, so an activation email today would hand someone a link to nothing. Until then
        // a farmer's password is set at registration, optionally, by whoever registers them.

        return ApiResponse(success = true, message = "Farmer status reviewed successfully.", data = updated)
    }
}

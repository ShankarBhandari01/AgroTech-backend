package com.farmerxential.agri.modules.audit.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.core.security.PermissionChecker
import com.farmerxential.agri.modules.audit.controller.AdminAuditLogApi
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.dto.response.AuditLogResponse
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.contracts.identity.UserDirectory
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class AdminAuditLogController(
    private val auditLogService: AuditLogService,
    private val userDirectory: UserDirectory,
    private val permissionChecker: PermissionChecker,
) : AdminAuditLogApi {

    override suspend fun getAuditLogs(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "15") limit: Int,
        @RequestParam(required = false) userId: String?,
        @RequestParam(required = false) actionType: String?,
        @RequestParam(required = false) entityType: String?,
        user: CurrentUser
    ): ApiResponse<PagedResponse<AuditLogResponse>> {
        val scopedUserId = scopeToOwnFarmers(userId, user)
        val result = auditLogService.getAuditLogs(page, limit, scopedUserId, actionType, entityType)
        return ApiResponse(success = true, message = "Audit logs fetched successfully.", data = result)
    }

    override suspend fun getPlatformAuditLogs(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "25") limit: Int,
        @RequestParam(required = false) userId: String?,
        @RequestParam(required = false) actionType: String?,
        @RequestParam(required = false) entityType: String?,
    ): ApiResponse<PagedResponse<AuditLogResponse>> {
        // No scopeToOwnFarmers here, deliberately. That narrowing exists so a worker holding
        // audit:read sees only the farmers they registered; this route is reached only by the
        // platform's own operator, for whom "everything" is the point.
        val result = auditLogService.getPlatformAuditLogs(page, limit, userId, actionType, entityType)
        return ApiResponse(success = true, message = "Estate audit trail fetched successfully.", data = result)
    }

    override suspend fun getUserActivity(
        @PathVariable userId: UUID,
        @RequestParam(defaultValue = "20") limit: Int,
        user: CurrentUser
    ): ApiResponse<List<UserActivityLog>> {
        scopeToOwnFarmers(userId.toString(), user)
        val data = auditLogService.getUserActivity(userId, limit)
        return ApiResponse(success = true, message = "User activity logs fetched successfully.", data = data)
    }

    /**
     * The subject whose trail the caller is actually allowed to read.
     *
     * The `@PreAuthorize` on this interface is permission-first, so holding `audit:read` is enough to
     * reach here — an extension worker included. That decides who may ask; this decides what they
     * get, and the two must not be confused: without this, granting a worker `audit:read` would hand
     * them every row in the tenant, staff logins included.
     *
     * Same scope, and the same reasoning, as `UsersController.getUserDetail`: a non-privileged caller
     * may read only users they registered. Non-admins can only ever create FARMER users, so a
     * `createdBy` match implies the subject is one of their farmers — there is no path to another
     * worker's records or to an admin's. Ids are unique across tenants, so a match is also proof the
     * subject is inside the caller's own.
     *
     * Read through `contracts.identity`, not the users module. Audit is a cross-cutting sink that
     * `auth` already depends on, so importing `users` here would close the cycle
     * `users -> auth -> audit -> users`. `UserBrief.createdBy` exists for exactly this question.
     *
     * Privilege is decided by PERMISSION, so a new custom role granted `users:read` is unrestricted
     * with no code change here; the admin-role check is only an OR safety net.
     *
     * An unfiltered request — no [requestedUserId] — is a tenant-wide dump, so it is refused rather
     * than silently narrowed. Returning one farmer's trail to someone who asked for everyone's would
     * be a quieter answer but a more confusing one.
     */
    private suspend fun scopeToOwnFarmers(requestedUserId: String?, user: CurrentUser): String? {
        val privileged = permissionChecker.hasAny(user, "users:read", "users:manage") ||
            user.roles.any { it in adminRoles }
        if (privileged) return requestedUserId

        val target = requestedUserId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            ?: throw AccessDeniedException("Ask for one farmer's activity; you cannot read the whole trail.")

        // Absence denies: an unknown subject, or one nobody registered, is not the caller's.
        if (userDirectory.findById(target)?.createdBy != user.userId) {
            throw AccessDeniedException("You can only view the activity of farmers you registered.")
        }
        return requestedUserId
    }

    private val adminRoles = setOf("ADMIN", "SUPER_ADMIN", "OWNER")
}

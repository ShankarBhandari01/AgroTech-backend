package com.farmerxential.agri.modules.audit.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.dto.response.AuditLogResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Admin Audit Logs", description = "System-wide admin audit log filtering and user activity timelines")
@RequestMapping("/admin-dashboard")
// Permission-first: holding audit:read is enough to ask. What comes back is scoped in the
// controller — a caller without users:read sees only the trail of farmers they registered.
@PreAuthorize(Authz.AUDIT_READ)
interface AdminAuditLogApi {

    /**
     * [actionType] filters on what happened — APPROVE, REJECT, CREATE, UPDATE, DELETE, VIEW, LOGIN,
     * LOGOUT — and [entityType] on what it happened to — farmer, user, role, intervention, auth.
     *
     * These replace the previous `action` and `resource` parameters, which matched the HTTP verb and
     * the full request path. No caller ever sent a value either column contained, so both filters
     * returned nothing at all.
     */
    @Operation(summary = "Get paginated system-wide audit logs, filtered by what happened and to what")
    @GetMapping("/audit-logs")
    suspend fun getAuditLogs(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "15") limit: Int,
        @RequestParam(required = false) userId: String?,
        @RequestParam(required = false) actionType: String?,
        @RequestParam(required = false) entityType: String?,
        user: CurrentUser
    ): ApiResponse<PagedResponse<AuditLogResponse>>

    @Operation(summary = "Get activity log timeline for specific user")
    @GetMapping("/users/{userId}/activity")
    suspend fun getUserActivity(
        @PathVariable userId: UUID,
        @RequestParam(defaultValue = "20") limit: Int,
        user: CurrentUser
    ): ApiResponse<List<UserActivityLog>>
}

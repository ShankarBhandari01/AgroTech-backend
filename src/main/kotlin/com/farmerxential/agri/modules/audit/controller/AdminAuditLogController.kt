package com.farmerxential.agri.modules.audit.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * Admin-wide audit views — distinct from the self-service /audit-logs in AuditLogController
 * (which scopes to the caller's own tenant). Same URL surface as before the god-controller
 * split (/admin-dashboard/audit-logs, /admin-dashboard/users/{userId}/activity), now owned by
 * the audit module instead of dashboard.
 */
@RestController
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class AdminAuditLogController(
    private val auditLogService: AuditLogService
) {

    @GetMapping("/audit-logs")
    suspend fun getAuditLogs(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "15") limit: Int,
        @RequestParam(required = false) userId: String?,
        @RequestParam(required = false) action: String?,
        @RequestParam(required = false) resource: String?
    ): ApiResponse<PagedResponse<UserActivityLog>> {
        val result = auditLogService.getAuditLogs(page, limit, userId, action, resource)
        return ApiResponse(success = true, message = "Audit logs fetched successfully.", data = result)
    }

    @GetMapping("/users/{userId}/activity")
    suspend fun getUserActivity(
        @PathVariable userId: UUID,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<List<UserActivityLog>> {
        val data = auditLogService.getUserActivity(userId, limit)
        return ApiResponse(success = true, message = "User activity logs fetched successfully.", data = data)
    }
}

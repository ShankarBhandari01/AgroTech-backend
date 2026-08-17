package com.farmerxential.agri.modules.audit.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.dto.response.AuditLogResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Admin Audit Logs", description = "System-wide admin audit log filtering and user activity timelines")
@RequestMapping("/admin-dashboard")
@PreAuthorize(Authz.AUDIT_READ)
interface AdminAuditLogApi {

    @Operation(summary = "Get paginated system-wide audit logs with filters")
    @GetMapping("/audit-logs")
    suspend fun getAuditLogs(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "15") limit: Int,
        @RequestParam(required = false) userId: String?,
        @RequestParam(required = false) action: String?,
        @RequestParam(required = false) resource: String?
    ): ApiResponse<PagedResponse<AuditLogResponse>>

    @Operation(summary = "Get activity log timeline for specific user")
    @GetMapping("/users/{userId}/activity")
    suspend fun getUserActivity(
        @PathVariable userId: UUID,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<List<UserActivityLog>>
}

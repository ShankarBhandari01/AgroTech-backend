package com.farmerxential.agri.modules.audit.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.audit.controller.AdminAuditLogApi
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.dto.response.AuditLogResponse
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class AdminAuditLogController(
    private val auditLogService: AuditLogService
) : AdminAuditLogApi {

    override suspend fun getAuditLogs(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "15") limit: Int,
        @RequestParam(required = false) userId: String?,
        @RequestParam(required = false) actionType: String?,
        @RequestParam(required = false) entityType: String?
    ): ApiResponse<PagedResponse<AuditLogResponse>> {
        val result = auditLogService.getAuditLogs(page, limit, userId, actionType, entityType)
        return ApiResponse(success = true, message = "Audit logs fetched successfully.", data = result)
    }

    override suspend fun getUserActivity(
        @PathVariable userId: UUID,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<List<UserActivityLog>> {
        val data = auditLogService.getUserActivity(userId, limit)
        return ApiResponse(success = true, message = "User activity logs fetched successfully.", data = data)
    }
}

package com.farmerxential.agri.modules.audit.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/audit-logs")
class AuditLogController(
    private val service: AuditLogService
) {

    @GetMapping
    suspend fun getLogs(
        @CurrentTenant tenantId: String
    ): Flow<UserActivityLog> {
        return service.getLogsByTenant(tenantId)
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun recordLog(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateAuditLogRequest
    ): ApiResponse<UserActivityLog> {
        val created = service.recordLog(tenantId, request)
        return ApiResponse(
            success = true,
            message = "Audit log recorded",
            data = created
        )
    }
}

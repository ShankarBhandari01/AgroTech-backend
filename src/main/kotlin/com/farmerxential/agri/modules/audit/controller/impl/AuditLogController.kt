package com.farmerxential.agri.modules.audit.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.audit.controller.AuditLogApi
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.web.bind.annotation.*

@RestController
class AuditLogController(
    private val service: AuditLogService
) : AuditLogApi {

    override suspend fun getLogs(
        @CurrentTenant tenantId: String
    ): Flow<UserActivityLog> {
        return service.getLogsByTenant(tenantId)
    }

    override suspend fun recordLog(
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

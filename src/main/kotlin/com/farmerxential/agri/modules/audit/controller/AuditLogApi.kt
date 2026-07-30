package com.farmerxential.agri.modules.audit.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

@Tag(name = "Audit Logs", description = "Tenant activity audit logging operations")
@RequestMapping("/audit-logs")
@PreAuthorize(Authz.AUDIT_READ)
interface AuditLogApi {

    @Operation(summary = "Get audit logs for tenant")
    @GetMapping
    suspend fun getLogs(
        @CurrentTenant tenantId: String
    ): Flow<UserActivityLog>

    @Operation(summary = "Record new audit log entry")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun recordLog(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateAuditLogRequest
    ): ApiResponse<UserActivityLog>
}

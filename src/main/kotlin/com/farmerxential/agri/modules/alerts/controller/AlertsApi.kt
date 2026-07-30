package com.farmerxential.agri.modules.alerts.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.alerts.dto.AlertResponse
import com.farmerxential.agri.modules.alerts.dto.CreateAlertRequest
import com.farmerxential.agri.modules.alerts.dto.UpdateAlertStatusRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Alerts", description = "Early warning and pest/weather alert operations")
@RequestMapping("/alerts")
interface AlertsApi {

    @Operation(summary = "Get active tenant alerts")
    @PreAuthorize(Authz.ALERTS_READ)
    @GetMapping
    suspend fun getActiveAlerts(
        @CurrentTenant tenantId: String
    ): Flow<AlertResponse>

    @Operation(summary = "Get alert by ID")
    @PreAuthorize(Authz.ALERTS_READ)
    @GetMapping("/{id}")
    suspend fun getAlertById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<AlertResponse>

    @Operation(summary = "Create a new early warning alert")
    @PreAuthorize(Authz.ALERTS_MANAGE)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createAlert(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateAlertRequest
    ): ApiResponse<AlertResponse>

    @Operation(summary = "Update alert status")
    @PreAuthorize(Authz.ALERTS_MANAGE)
    @PatchMapping("/{id}/status")
    suspend fun updateAlertStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateAlertStatusRequest
    ): ApiResponse<AlertResponse>

    @Operation(summary = "Delete an alert")
    @PreAuthorize(Authz.ALERTS_MANAGE)
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun deleteAlert(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    )
}

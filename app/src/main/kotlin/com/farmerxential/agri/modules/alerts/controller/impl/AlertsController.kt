package com.farmerxential.agri.modules.alerts.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.alerts.controller.AlertsApi
import com.farmerxential.agri.modules.alerts.domain.usecase.AlertService
import com.farmerxential.agri.modules.alerts.dto.AlertResponse
import com.farmerxential.agri.modules.alerts.dto.CreateAlertRequest
import com.farmerxential.agri.modules.alerts.dto.UpdateAlertStatusRequest
import com.farmerxential.agri.modules.alerts.dto.toResponse
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class AlertsController(
    private val alertService: AlertService
) : AlertsApi {

    override suspend fun getActiveAlerts(@CurrentTenant tenantId: String): Flow<AlertResponse> {
        return alertService.getActiveAlerts(tenantId).map { it.toResponse() }
    }

    override suspend fun getAlertById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<AlertResponse> {
        val alert = alertService.getAlertById(tenantId, id)
        return ApiResponse(success = true, message = "Alert retrieved", data = alert.toResponse())
    }

    override suspend fun createAlert(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateAlertRequest
    ): ApiResponse<AlertResponse> {
        val created = alertService.createAlert(tenantId, request)
        return ApiResponse(success = true, message = "Alert created successfully", data = created.toResponse())
    }

    override suspend fun updateAlertStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateAlertStatusRequest
    ): ApiResponse<AlertResponse> {
        val updated = alertService.updateAlertStatus(tenantId, id, request.status)
        return ApiResponse(success = true, message = "Alert status updated", data = updated.toResponse())
    }

    override suspend fun deleteAlert(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ) {
        alertService.deleteAlert(tenantId, id)
    }
}

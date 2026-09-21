package com.farmerxential.agri.modules.dashboard.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.dashboard.dto.request.ExportReportRequest
import com.farmerxential.agri.modules.dashboard.dto.response.*
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

@Tag(name = "Dashboard & Analytics", description = "Admin dashboard overview, widget statistics, interventions, and reporting export operations")
@RequestMapping("/admin-dashboard")
@PreAuthorize(Authz.DASHBOARD_READ)
interface DashboardApi {

    @Operation(summary = "Get aggregated admin dashboard overview")
    @GetMapping("/overview")
    suspend fun getOverview(@CurrentTenant tenantId: String): ApiResponse<DashboardOverview>

    @Operation(summary = "Get dashboard high-level statistics")
    @GetMapping("/stats")
    suspend fun getStats(@CurrentTenant tenantId: String): ApiResponse<DashboardStats>

    @Operation(summary = "Get active early-warning alerts for dashboard")
    @GetMapping("/active-alerts")
    suspend fun getActiveAlerts(@CurrentTenant tenantId: String): ApiResponse<List<ActiveAlertItem>>

    @Operation(summary = "Get crop health metrics")
    @GetMapping("/crop-health")
    suspend fun getCropHealth(@CurrentTenant tenantId: String): ApiResponse<CropHealthMetrics>

    @Operation(summary = "Get recent intervention logs")
    @GetMapping("/interventions")
    suspend fun getInterventions(@CurrentTenant tenantId: String): ApiResponse<List<InterventionItem>>

    @Operation(summary = "Create a new intervention log")
    @PostMapping("/interventions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Authz.FARMERS_MANAGE)
    suspend fun createIntervention(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateInterventionRequest
    ): ApiResponse<Intervention>

    @Operation(summary = "Get today's weather summary")
    @GetMapping("/weather-today")
    suspend fun getWeatherToday(@CurrentTenant tenantId: String): ApiResponse<TodayWeatherSummary>

    @Operation(summary = "Get report summary statistics")
    @PreAuthorize(Authz.REPORTS_READ)
    @GetMapping("/reports/summary")
    suspend fun getReportSummary(@CurrentTenant tenantId: String): ApiResponse<ReportSummary>

    @Operation(summary = "Get intervention report logs")
    @PreAuthorize(Authz.REPORTS_READ)
    @GetMapping("/reports/interventions")
    suspend fun getInterventionsReport(@CurrentTenant tenantId: String): ApiResponse<List<InterventionItem>>

    @Operation(summary = "Get extension worker performance report")
    @PreAuthorize(Authz.REPORTS_READ)
    @GetMapping("/reports/extension-workers")
    suspend fun getExtensionWorkersReport(@CurrentTenant tenantId: String): ApiResponse<List<ExtensionWorkerReportItem>>

    @Operation(summary = "Export analytics report PDF/CSV")
    @PreAuthorize(Authz.REPORTS_READ)
    @PostMapping("/reports/export")
    suspend fun exportReport(
        @CurrentTenant tenantId: String,
        @RequestBody(required = false) body: ExportReportRequest?
    ): ApiResponse<ReportExport>
}

//TODO we need separate module for reports,

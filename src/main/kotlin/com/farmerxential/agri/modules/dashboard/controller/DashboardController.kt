package com.farmerxential.agri.modules.dashboard.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.dashboard.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.dashboard.dto.response.ActiveAlertItem
import com.farmerxential.agri.modules.dashboard.dto.response.CropHealthMetrics
import com.farmerxential.agri.modules.dashboard.dto.response.DashboardStats
import com.farmerxential.agri.modules.dashboard.dto.response.ExtensionWorkerReportItem
import com.farmerxential.agri.modules.dashboard.dto.response.InterventionItem
import com.farmerxential.agri.modules.dashboard.dto.response.ReportExport
import com.farmerxential.agri.modules.dashboard.dto.response.ReportSummary
import com.farmerxential.agri.modules.dashboard.dto.response.TodayWeatherSummary
import com.farmerxential.agri.modules.dashboard.service.DashboardService
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardActiveAlertsUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardCropHealthUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardExtensionWorkersReportUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardInterventionsUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardReportExportUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardReportSummaryUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardStatsUseCase
import com.farmerxential.agri.modules.dashboard.usecase.AdminDashboardWeatherTodayUseCase
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

/**
 * Dashboard-widget reads (stats/alerts/crop-health/weather/interventions) and reporting/analytics
 * only. Tenant settings/management, regions, specialties, crops, and audit logs used to live here
 * too — split out into their own modules (tenant/regions/specialties/crops/audit) since none of
 * those are actually "dashboard" concerns; this controller had become exactly the kind of
 * god-class that split avoids. URL paths are unchanged from before the split.
 */
@RestController
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class DashboardController(
    private val dashboardService: DashboardService,
    private val statsUseCase: AdminDashboardStatsUseCase,
    private val activeAlertsUseCase: AdminDashboardActiveAlertsUseCase,
    private val cropHealthUseCase: AdminDashboardCropHealthUseCase,
    private val interventionsUseCase: AdminDashboardInterventionsUseCase,
    private val weatherTodayUseCase: AdminDashboardWeatherTodayUseCase,
    private val reportSummaryUseCase: AdminDashboardReportSummaryUseCase,
    private val extensionWorkersReportUseCase: AdminDashboardExtensionWorkersReportUseCase,
    private val reportExportUseCase: AdminDashboardReportExportUseCase
) {

    @GetMapping("/stats")
    suspend fun getStats(@CurrentTenant tenantId: String): ApiResponse<DashboardStats> {
        return ApiResponse(success = true, message = "Dashboard stats retrieved", data = statsUseCase.execute(tenantId))
    }

    @GetMapping("/active-alerts")
    suspend fun getActiveAlerts(@CurrentTenant tenantId: String): ApiResponse<List<ActiveAlertItem>> {
        return ApiResponse(success = true, message = "Active alerts retrieved", data = activeAlertsUseCase.execute(tenantId))
    }

    @GetMapping("/crop-health")
    suspend fun getCropHealth(@CurrentTenant tenantId: String): ApiResponse<CropHealthMetrics> {
        return ApiResponse(success = true, message = "Crop health metrics retrieved", data = cropHealthUseCase.execute(tenantId))
    }

    @GetMapping("/interventions")
    suspend fun getInterventions(@CurrentTenant tenantId: String): ApiResponse<List<InterventionItem>> {
        return ApiResponse(success = true, message = "Interventions retrieved", data = interventionsUseCase.execute(tenantId))
    }

    @PostMapping("/interventions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    suspend fun createIntervention(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateInterventionRequest
    ): ApiResponse<Intervention> {
        val created = dashboardService.createIntervention(tenantId, request)
        return ApiResponse(success = true, message = "Intervention created successfully.", data = created)
    }

    @GetMapping("/weather-today")
    suspend fun getWeatherToday(@CurrentTenant tenantId: String): ApiResponse<TodayWeatherSummary> {
        return ApiResponse(success = true, message = "Today's weather summary retrieved", data = weatherTodayUseCase.execute(tenantId))
    }

    // --- Reports & Analytics ---

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @GetMapping("/reports/summary")
    suspend fun getReportSummary(@CurrentTenant tenantId: String): ApiResponse<ReportSummary> {
        val data = reportSummaryUseCase.execute(tenantId)
        return ApiResponse(success = true, message = "Report summary fetched successfully.", data = data)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @GetMapping("/reports/interventions")
    suspend fun getInterventionsReport(@CurrentTenant tenantId: String): ApiResponse<List<InterventionItem>> {
        val data = interventionsUseCase.execute(tenantId)
        return ApiResponse(success = true, message = "Intervention report logs fetched successfully.", data = data)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @GetMapping("/reports/extension-workers")
    suspend fun getExtensionWorkersReport(@CurrentTenant tenantId: String): ApiResponse<List<ExtensionWorkerReportItem>> {
        val data = extensionWorkersReportUseCase.execute(tenantId)
        return ApiResponse(success = true, message = "Extension worker report directory fetched successfully.", data = data)
    }

    data class ExportReportRequest(val type: String? = null)

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PostMapping("/reports/export")
    suspend fun exportReport(
        @CurrentTenant tenantId: String,
        @RequestBody(required = false) body: ExportReportRequest?
    ): ApiResponse<ReportExport> {
        val reportType = body?.type ?: "pdf"
        val data = reportExportUseCase.execute(tenantId, reportType)
        return ApiResponse(success = true, message = "${reportType.uppercase()} report exported successfully.", data = data)
    }
}

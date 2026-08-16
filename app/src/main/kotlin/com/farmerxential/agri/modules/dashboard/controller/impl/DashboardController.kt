package com.farmerxential.agri.modules.dashboard.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.dashboard.controller.DashboardApi
import com.farmerxential.agri.modules.dashboard.dto.request.ExportReportRequest
import com.farmerxential.agri.modules.dashboard.dto.response.*
import com.farmerxential.agri.modules.dashboard.domain.usecase.*
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.usecase.InterventionService
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.*

@RestController
class DashboardController(
    private val interventionService: InterventionService,
    private val statsUseCase: AdminDashboardStatsUseCase,
    private val activeAlertsUseCase: AdminDashboardActiveAlertsUseCase,
    private val cropHealthUseCase: AdminDashboardCropHealthUseCase,
    private val interventionsUseCase: AdminDashboardInterventionsUseCase,
    private val overviewUseCase: AdminDashboardOverviewUseCase,
    private val weatherTodayUseCase: AdminDashboardWeatherTodayUseCase,
    private val reportSummaryUseCase: AdminDashboardReportSummaryUseCase,
    private val extensionWorkersReportUseCase: AdminDashboardExtensionWorkersReportUseCase,
    private val reportExportUseCase: AdminDashboardReportExportUseCase
) : DashboardApi {

    override suspend fun getOverview(@CurrentTenant tenantId: String): ApiResponse<DashboardOverview> {
        return ApiResponse(success = true, message = "Dashboard overview retrieved", data = overviewUseCase.execute(tenantId))
    }

    override suspend fun getStats(@CurrentTenant tenantId: String): ApiResponse<DashboardStats> {
        return ApiResponse(success = true, message = "Dashboard stats retrieved", data = statsUseCase.execute(tenantId))
    }

    override suspend fun getActiveAlerts(@CurrentTenant tenantId: String): ApiResponse<List<ActiveAlertItem>> {
        return ApiResponse(success = true, message = "Active alerts retrieved", data = activeAlertsUseCase.execute(tenantId))
    }

    override suspend fun getCropHealth(@CurrentTenant tenantId: String): ApiResponse<CropHealthMetrics> {
        return ApiResponse(success = true, message = "Crop health metrics retrieved", data = cropHealthUseCase.execute(tenantId))
    }

    override suspend fun getInterventions(@CurrentTenant tenantId: String): ApiResponse<List<InterventionItem>> {
        return ApiResponse(success = true, message = "Interventions retrieved", data = interventionsUseCase.execute(tenantId))
    }

    override suspend fun createIntervention(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateInterventionRequest
    ): ApiResponse<Intervention> {
        val created = interventionService.create(tenantId, request)
        return ApiResponse(success = true, message = "Intervention created successfully.", data = created)
    }

    override suspend fun getWeatherToday(@CurrentTenant tenantId: String): ApiResponse<TodayWeatherSummary> {
        return ApiResponse(success = true, message = "Today's weather summary retrieved", data = weatherTodayUseCase.execute(tenantId))
    }

    override suspend fun getReportSummary(@CurrentTenant tenantId: String): ApiResponse<ReportSummary> {
        val data = reportSummaryUseCase.execute(tenantId)
        return ApiResponse(success = true, message = "Report summary fetched successfully.", data = data)
    }

    override suspend fun getInterventionsReport(@CurrentTenant tenantId: String): ApiResponse<List<InterventionItem>> {
        val data = interventionsUseCase.execute(tenantId)
        return ApiResponse(success = true, message = "Intervention report logs fetched successfully.", data = data)
    }

    override suspend fun getExtensionWorkersReport(@CurrentTenant tenantId: String): ApiResponse<List<ExtensionWorkerReportItem>> {
        val data = extensionWorkersReportUseCase.execute(tenantId)
        return ApiResponse(success = true, message = "Extension worker report directory fetched successfully.", data = data)
    }

    override suspend fun exportReport(
        @CurrentTenant tenantId: String,
        @RequestBody(required = false) body: ExportReportRequest?
    ): ApiResponse<ReportExport> {
        val reportType = body?.type ?: "pdf"
        val data = reportExportUseCase.execute(tenantId, reportType)
        return ApiResponse(success = true, message = "${reportType.uppercase()} report exported successfully.", data = data)
    }
}

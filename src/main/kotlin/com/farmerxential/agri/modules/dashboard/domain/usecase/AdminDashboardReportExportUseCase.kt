package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.modules.dashboard.dto.response.ReportExport
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class AdminDashboardReportExportUseCase(
    private val summaryUseCase: AdminDashboardReportSummaryUseCase,
    private val interventionsUseCase: AdminDashboardInterventionsUseCase,
    private val extensionWorkersReportUseCase: AdminDashboardExtensionWorkersReportUseCase
) {
    suspend fun execute(tenantId: String, reportType: String): ReportExport = ReportExport(
        reportType = reportType,
        generatedAt = LocalDateTime.now().toString(),
        summary = summaryUseCase.execute(tenantId),
        interventions = interventionsUseCase.execute(tenantId),
        extensionWorkers = extensionWorkersReportUseCase.execute(tenantId)
    )
}

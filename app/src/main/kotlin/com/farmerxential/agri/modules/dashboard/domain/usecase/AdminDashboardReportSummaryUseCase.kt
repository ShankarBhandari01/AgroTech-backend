package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.modules.dashboard.dto.response.AlertTrendWeek
import com.farmerxential.agri.modules.dashboard.dto.response.ReportSummary
import org.springframework.stereotype.Component

@Component
class AdminDashboardReportSummaryUseCase(
    private val interventionsUseCase: AdminDashboardInterventionsUseCase,
    private val extensionWorkersReportUseCase: AdminDashboardExtensionWorkersReportUseCase
) {
    suspend fun execute(tenantId: String): ReportSummary {
        val interventions = interventionsUseCase.execute(tenantId)
        val workers = extensionWorkersReportUseCase.execute(tenantId)

        return ReportSummary(
            // No alerts table exists yet (matches Nest, which also hardcodes this 6-week trend
            // from static demo constants rather than a real query).
            alertTrendData = STATIC_ALERT_TREND_DEMO_DATA,
            totalInterventions = interventions.size,
            totalWorkers = workers.size,
            completedInterventions = interventions.count { it.status == "completed" },
            inProgressInterventions = interventions.count { it.status == "in_progress" }
        )
    }

    companion object {
        private val STATIC_ALERT_TREND_DEMO_DATA = listOf(
            AlertTrendWeek("Wk 1", critical = 12, high = 24, medium = 45, low = 80),
            AlertTrendWeek("Wk 2", critical = 9, high = 30, medium = 50, low = 75),
            AlertTrendWeek("Wk 3", critical = 15, high = 20, medium = 60, low = 90),
            AlertTrendWeek("Wk 4", critical = 8, high = 18, medium = 40, low = 85),
            AlertTrendWeek("Wk 5", critical = 14, high = 28, medium = 52, low = 95),
            AlertTrendWeek("Wk 6", critical = 6, high = 15, medium = 38, low = 70)
        )
    }
}

package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.modules.dashboard.dto.response.DashboardOverview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.springframework.stereotype.Component

/**
 * Composes the whole dashboard in one call by running the existing per-widget use cases in
 * parallel. This is the app-layer aggregation behind GET /admin-dashboard/overview — it replaces
 * ~5 separate frontend round-trips with one, without moving business logic into the database.
 */
@Component
class AdminDashboardOverviewUseCase(
    private val statsUseCase: AdminDashboardStatsUseCase,
    private val activeAlertsUseCase: AdminDashboardActiveAlertsUseCase,
    private val cropHealthUseCase: AdminDashboardCropHealthUseCase,
    private val interventionsUseCase: AdminDashboardInterventionsUseCase,
    private val weatherTodayUseCase: AdminDashboardWeatherTodayUseCase
) {
    suspend fun execute(tenantId: String): DashboardOverview = coroutineScope {
        val stats = async { statsUseCase.execute(tenantId) }
        val alerts = async { activeAlertsUseCase.execute(tenantId) }
        val cropHealth = async { cropHealthUseCase.execute(tenantId) }
        val interventions = async { interventionsUseCase.execute(tenantId) }
        val weatherToday = async { weatherTodayUseCase.execute(tenantId) }

        DashboardOverview(
            stats = stats.await(),
            alerts = alerts.await(),
            cropHealth = cropHealth.await(),
            interventions = interventions.await(),
            weatherToday = weatherToday.await()
        )
    }
}

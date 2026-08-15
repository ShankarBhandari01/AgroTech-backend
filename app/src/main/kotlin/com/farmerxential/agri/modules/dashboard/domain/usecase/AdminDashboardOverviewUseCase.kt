package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.modules.dashboard.dto.response.DashboardOverview
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.springframework.stereotype.Component

/**
 * Composes the whole dashboard in one call by running the existing per-widget use cases in
 * parallel. This is the app-layer aggregation behind GET /admin-dashboard/overview — it replaces
 * ~5 separate frontend round-trips with one, without moving business logic into the database.
 *
 * Cached, and the only endpoint on this branch that is. Not because any single query is slow — the
 * heaviest one measures well under a millisecond with every buffer already resident — but because
 * this is a fan-out: five use cases, one of which issues five repository calls of its own, plus the
 * external weather API. It is also the dashboard's landing call, so it runs on every page load.
 *
 * The cache is tenant-scoped by construction (see TenantScopedCache) — Redis has no row-level
 * security, and a shared key here would serve one organisation's figures to another.
 *
 * The TTL is short on purpose. These are operational numbers people watch to make decisions, and a
 * stale alert count is worse than a slow one; a minute is enough to absorb a page load without
 * anyone reading yesterday's figures.
 */
@Component
class AdminDashboardOverviewUseCase(
    private val statsUseCase: AdminDashboardStatsUseCase,
    private val activeAlertsUseCase: AdminDashboardActiveAlertsUseCase,
    private val cropHealthUseCase: AdminDashboardCropHealthUseCase,
    private val interventionsUseCase: AdminDashboardInterventionsUseCase,
    private val weatherTodayUseCase: AdminDashboardWeatherTodayUseCase,
    private val cache: TenantScopedCache,
    private val cacheProperties: CacheProperties,
) {
    suspend fun execute(tenantId: String): DashboardOverview =
        cache.getOrLoad(DASHBOARD_CACHE, "overview", cacheProperties.dashboardOverview) { build(tenantId) }

    private suspend fun build(tenantId: String): DashboardOverview = coroutineScope {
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

    private companion object {
        const val DASHBOARD_CACHE = "dashboard_overview"
    }
}

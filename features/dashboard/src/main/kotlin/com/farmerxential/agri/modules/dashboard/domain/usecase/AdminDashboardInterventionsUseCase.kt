package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.dashboard.dto.response.InterventionItem
import com.farmerxential.agri.modules.interventions.domain.InterventionCaches
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component

@Component
class AdminDashboardInterventionsUseCase(
    private val interventionRepository: InterventionRepositoryPort,
    private val userRepository: UserRepositoryPort,
    private val regionRepository: RegionRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val cache: TenantScopedCache,
    private val cacheProperties: CacheProperties
) {
    /**
     * Cached, and this one entry backs BOTH `GET /admin-dashboard/interventions` and
     * `/interventions-report` — DashboardController calls this same use case for each, so there is
     * one list to cache rather than two.
     *
     * Correctness here comes from eviction rather than the TTL: InterventionServiceImpl drops this
     * entry on every write, so somebody logging an intervention sees it immediately instead of
     * waiting out the window. The TTL is the backstop for a write that happens with no tenant in
     * context, where the eviction is a no-op.
     */
    suspend fun execute(tenantId: String): List<InterventionItem> =
        cache.getOrLoad(
            InterventionCaches.DASHBOARD_LIST,
            InterventionCaches.DASHBOARD_LIST_KEY,
            cacheProperties.dashboardInterventions,
        ) { build(tenantId) }

    private suspend fun build(tenantId: String): List<InterventionItem> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyList()
        val interventions = interventionRepository.findAllForTenant(tenantUuid).toList()

        // Both lookups are one batched query for the whole page, not one per row. The names are
        // resolved HERE rather than in the interventions module because this is where the
        // dashboard -> users and dashboard -> regions edges already exist.
        val workerIds = interventions.mapNotNull { it.extensionWorkerId }.distinct()
        val workerNames = if (workerIds.isEmpty()) {
            emptyMap()
        } else {
            userRepository.findAllById(workerIds)
                .map { it.id to "${it.firstName} ${it.lastName}" }
                .toList()
                .toMap()
        }

        val regionIds = interventions.mapNotNull { it.regionId }.distinct()
        val regionNames = if (regionIds.isEmpty()) {
            emptyMap()
        } else {
            regionRepository.findAllById(regionIds)
                .map { it.id to it.name }
                .toList()
                .toMap()
        }

        return interventions.map { intervention ->
            InterventionItem(
                id = intervention.id.toString(),
                title = intervention.title,
                assignedTo = intervention.extensionWorkerId?.let { workerNames[it] } ?: "Unassigned",
                interventionType = intervention.type,
                // The wire spelling, unchanged: this endpoint has always sent "in_progress", and
                // the enum's Kotlin name (IN_PROGRESS) must not leak out through a toString().
                status = intervention.status.wire,
                date = intervention.scheduledDate?.toString() ?: intervention.createdAt.toString(),
                regionName = intervention.regionId?.let { regionNames[it] },
                scheduledDate = intervention.scheduledDate?.toString(),
                notes = intervention.notes,
                outcome = intervention.outcome
            )
        }
    }

}

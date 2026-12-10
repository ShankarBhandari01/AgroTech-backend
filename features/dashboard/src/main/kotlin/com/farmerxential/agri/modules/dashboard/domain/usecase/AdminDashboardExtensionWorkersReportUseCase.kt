package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.contracts.farmer.FarmerStatsReader
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.modules.dashboard.dto.response.ExtensionWorkerReportItem
import com.farmerxential.agri.contracts.workers.ExtensionWorkerDirectory
import com.farmerxential.agri.contracts.regions.RegionDirectory
import com.farmerxential.agri.contracts.specialties.SpecialtyDirectory
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component

@Component
class AdminDashboardExtensionWorkersReportUseCase(
    private val workerDirectory: ExtensionWorkerDirectory,
    private val specialtyDirectory: SpecialtyDirectory,
    private val userDirectory: UserDirectory,
    private val farmerStats: FarmerStatsReader,
    private val regionDirectory: RegionDirectory,
    private val tenantResolver: TenantResolver,
    private val cache: TenantScopedCache,
    private val cacheProperties: CacheProperties
) {
    /**
     * Cached: this is the one dashboard read with a per-row query still in it — specialties are
     * fetched inside the `workers.map`, so the cost grows with the size of the directory while the
     * other lookups are batched.
     *
     * `farmersRegistered` moves every time anyone registers a farmer, so the report trails reality
     * by up to the `dashboardReports` TTL — five minutes. Deliberate: evicting on registration
     * would mean `users` reaching into this module's cache key.
     */
    suspend fun execute(tenantId: String): List<ExtensionWorkerReportItem> =
        cache.getOrLoad(CACHE_NAME, CACHE_KEY, cacheProperties.dashboardReports) { build(tenantId) }

    private suspend fun build(tenantId: String): List<ExtensionWorkerReportItem> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyList()
        val workers = workerDirectory.findAllByTenantId(tenantUuid)
        if (workers.isEmpty()) return emptyList()

        val usersById = userDirectory.findAllById(workers.map { it.userId }.distinct())
            .toList()
            .associateBy { it.id }
        val regionsById = regionDirectory.findAllById(workers.map { it.regionId }.distinct())
            .toList()
            .associateBy { it.id }
        val farmersByCreator = farmerStats.countFarmersByCreator(tenantUuid)

        return workers.map { worker ->
            val user = usersById[worker.userId]
            val region = regionsById[worker.regionId]
            val specialtyNames = workerDirectory.findSpecialtyIdsForWorker(worker.id)
                .mapNotNull { specialtyDirectory.nameOf(it) }

            ExtensionWorkerReportItem(
                id = worker.id.toString(),
                userId = worker.userId.toString(),
                name = user?.let { "${it.firstName} ${it.lastName}" } ?: "Extension Agent",
                email = user?.email ?: "",
                phone = user?.phone ?: "",
                regionId = worker.regionId.toString(),
                regionName = region?.name ?: "Unassigned",
                // Absent from the map means this worker has registered nobody, which is a real
                // zero and a row that must still appear — a directory that hides its idle half is
                // not a report.
                farmersRegistered = (farmersByCreator[worker.userId] ?: 0L).toInt(),
                specialties = specialtyNames.ifEmpty { listOf("Agronomy") }
            )
        }
    }

    private companion object {
        const val CACHE_NAME = "dashboard_extension_workers"
        const val CACHE_KEY = "report"
    }
}

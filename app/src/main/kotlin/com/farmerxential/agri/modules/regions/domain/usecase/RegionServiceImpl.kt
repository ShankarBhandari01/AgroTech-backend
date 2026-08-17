package com.farmerxential.agri.modules.regions.domain.usecase

import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.util.UUID

/**
 * Regions are a global lookup table, not tenant-scoped — matches Nest's own
 * AdminDashboardRepository.getRegions/createRegion/etc. Depends only on [RegionRepositoryPort]
 * (the domain contract), never on R2DBC or [com.farmerxential.agri.modules.regions.data.entity.RegionEntity]
 * directly — that's the whole point of the port: this class can be unit-tested against a fake
 * port with no Spring/R2DBC involved at all.
 */
@Service
class RegionServiceImpl(
    private val regionRepository: RegionRepositoryPort,
    private val cache: CacheService,
    private val cacheProperties: CacheProperties
) : RegionService {

    /**
     * Cached in the UNSCOPED [CacheService], not TenantScopedCache, and that is the point: regions
     * carry no tenant column and `findAll()` takes no tenant, so there is one list for everybody.
     * Cached per tenant instead, an edit here would evict only the editor's copy and leave every
     * other organisation reading the old list until the TTL expired.
     *
     * Returns a List rather than the Flow it used to: RegionsController immediately called
     * `.toList()` on it, so nothing ever streamed, and a cached collection is a list however it is
     * dressed up.
     */
    override suspend fun getAllRegions(): List<Region> =
        cache.getOrLoad(CACHE_NAME, CACHE_KEY, cacheProperties.referenceData) {
            regionRepository.findAll().toList()
        }

    override suspend fun createRegion(request: CreateRegionRequest): Region = regionRepository.save(
        Region(
            id = null,
            name = request.name,
            district = request.district ?: request.name,
            latitude = request.latitude ?: DEFAULT_LATITUDE,
            longitude = request.longitude ?: DEFAULT_LONGITUDE,
            areaHectares = request.areaHectares ?: DEFAULT_AREA_HECTARES,
            farmersCount = request.farmersCount ?: DEFAULT_FARMERS_COUNT
        )
    ).also { evict() }

    override suspend fun updateRegion(id: UUID, request: UpdateRegionRequest): Region {
        val existing = regionRepository.findById(id) ?: throw IllegalArgumentException("Region not found: $id")
        val updated = existing.copy(
            name = request.name ?: existing.name,
            district = request.district ?: existing.district,
            latitude = request.latitude ?: existing.latitude,
            longitude = request.longitude ?: existing.longitude,
            areaHectares = request.areaHectares ?: existing.areaHectares,
            farmersCount = request.farmersCount ?: existing.farmersCount
        )
        return regionRepository.save(updated).also { evict() }
    }

    override suspend fun deleteRegion(id: UUID) {
        regionRepository.findById(id) ?: throw IllegalArgumentException("Region not found: $id")
        regionRepository.deleteById(id)
        evict()
    }

    /** Only ever one entry, so the whole list is dropped and rebuilt on the next read. */
    private suspend fun evict() = cache.evict(CACHE_NAME, CACHE_KEY)

    companion object {
        private val DEFAULT_LATITUDE = BigDecimal("9.0765")
        private val DEFAULT_LONGITUDE = BigDecimal("7.3986")
        private const val DEFAULT_AREA_HECTARES = 15000
        private const val DEFAULT_FARMERS_COUNT = 120
        private const val CACHE_NAME = "regions"
        private const val CACHE_KEY = "all"
    }
}

package com.farmerxential.agri.modules.regions.domain.usecase

import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.util.UUID

interface RegionService {
    fun getAllRegions(): Flow<Region>
    suspend fun createRegion(request: CreateRegionRequest): Region
    suspend fun updateRegion(id: UUID, request: UpdateRegionRequest): Region
    suspend fun deleteRegion(id: UUID)
}

/**
 * Regions are a global lookup table, not tenant-scoped — matches Nest's own
 * AdminDashboardRepository.getRegions/createRegion/etc. Depends only on [RegionRepositoryPort]
 * (the domain contract), never on R2DBC or [com.farmerxential.agri.modules.regions.data.entity.RegionEntity]
 * directly — that's the whole point of the port: this class can be unit-tested against a fake
 * port with no Spring/R2DBC involved at all.
 */
@Service
class RegionServiceImpl(
    private val regionRepository: RegionRepositoryPort
) : RegionService {
    override fun getAllRegions(): Flow<Region> = regionRepository.findAll()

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
    )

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
        return regionRepository.save(updated)
    }

    override suspend fun deleteRegion(id: UUID) {
        regionRepository.findById(id) ?: throw IllegalArgumentException("Region not found: $id")
        regionRepository.deleteById(id)
    }

    companion object {
        private val DEFAULT_LATITUDE = BigDecimal("9.0765")
        private val DEFAULT_LONGITUDE = BigDecimal("7.3986")
        private const val DEFAULT_AREA_HECTARES = 15000
        private const val DEFAULT_FARMERS_COUNT = 120
    }
}

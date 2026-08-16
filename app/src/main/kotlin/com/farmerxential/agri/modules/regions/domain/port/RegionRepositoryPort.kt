package com.farmerxential.agri.modules.regions.domain.port

import com.farmerxential.agri.modules.regions.domain.model.Region
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Domain-facing repository contract — the only way domain/use-case code is allowed to reach
 * region storage. [com.farmerxential.agri.modules.regions.data.repository.RegionRepositoryAdapter]
 * is the sole implementation, backed by R2DBC; nothing outside the data layer may depend on
 * Spring Data or the persistence entity directly (this is what a "port" buys over injecting
 * RegionR2dbcRepository everywhere: other modules, e.g. dashboard's weather-today use case, now
 * go through this interface instead of reaching into regions' own data layer).
 */
interface RegionRepositoryPort {
    fun findAll(): Flow<Region>
    fun findAllById(ids: Collection<UUID>): Flow<Region>
    suspend fun findById(id: UUID): Region?
    /** Resolve a region by its name (case-insensitive), e.g. to derive a farm's region from its state. */
    suspend fun findByName(name: String): Region?
    suspend fun save(region: Region): Region
    suspend fun deleteById(id: UUID)
    suspend fun findFirstForTenant(tenantId: UUID): Region?
}

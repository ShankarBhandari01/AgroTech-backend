package com.farmerxential.agri.modules.regions.data.repository

import com.farmerxential.agri.modules.regions.data.entity.RegionEntity
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

/** The only class in this codebase allowed to know both [Region] and [RegionEntity] exist. */
@Component
class RegionRepositoryAdapter(
    private val repository: RegionR2dbcRepository
) : RegionRepositoryPort {

    override fun findAll(): Flow<Region> = repository.findAll().map { it.toDomain() }

    override fun findAllById(ids: Collection<UUID>): Flow<Region> = repository.findAllById(ids).map { it.toDomain() }

    override suspend fun findById(id: UUID): Region? = repository.findById(id)?.toDomain()

    override suspend fun findByName(name: String): Region? = repository.findByNameIgnoreCase(name)?.toDomain()

    override suspend fun save(region: Region): Region = repository.save(region.toEntity()).toDomain()

    override suspend fun deleteById(id: UUID) = repository.deleteById(id)

    override suspend fun findFirstForTenant(tenantId: UUID): Region? =
        repository.findFirstForTenant(tenantId)?.toDomain()

    private fun RegionEntity.toDomain() = Region(
        id = id,
        name = name,
        district = district,
        latitude = latitude,
        longitude = longitude,
        areaHectares = areaHectares,
        farmersCount = farmersCount
    )

    private fun Region.toEntity() = RegionEntity(
        id = id,
        name = name,
        district = district,
        latitude = latitude,
        longitude = longitude,
        areaHectares = areaHectares,
        farmersCount = farmersCount
    )
}

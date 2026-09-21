package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FishUnitSpeciesEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FishUnitSpeciesR2dbcRepository : CoroutineCrudRepository<FishUnitSpeciesEntity, UUID> {

    fun findAllByFarmId(farmId: UUID): Flow<FishUnitSpeciesEntity>

    suspend fun deleteAllByFarmId(farmId: UUID)

    @Query("""
        INSERT INTO fish_unit_species (farm_id, species, tenant_id)
        VALUES (:farmId, :species, :tenantId)
        ON CONFLICT DO NOTHING
    """)
    suspend fun link(farmId: UUID, species: String, tenantId: UUID)
}

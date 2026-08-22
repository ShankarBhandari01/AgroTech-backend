package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.LivestockAnimalEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface LivestockAnimalR2dbcRepository : CoroutineCrudRepository<LivestockAnimalEntity, UUID> {

    fun findAllByFarmId(farmId: UUID): Flow<LivestockAnimalEntity>

    suspend fun deleteAllByFarmId(farmId: UUID)

    /**
     * Which of these animal-type ids are real.
     *
     * Reads the `animal_types` catalogue directly — a SQL join across a module boundary rather than a
     * Kotlin import, the same thing FarmCropR2dbcRepository does for `crops`. It is what turns an
     * unknown id into a 400 naming the id instead of a foreign-key violation naming a constraint.
     */
    @Query("SELECT id FROM animal_types WHERE id IN (:ids)")
    fun existingAnimalTypeIds(ids: Collection<UUID>): Flow<UUID>
}

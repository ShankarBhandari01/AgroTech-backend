package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FarmCropEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmCropR2dbcRepository : CoroutineCrudRepository<FarmCropEntity, UUID> {

    fun findAllByFarmId(farmId: UUID): Flow<FarmCropEntity>

    suspend fun deleteAllByFarmId(farmId: UUID)

    // Explicit INSERT rather than save(): the PK is composite, so R2DBC cannot tell a new row from
    // an existing one by id-nullness the way it does for farms. ON CONFLICT makes re-adding a crop
    // the farmer already has a no-op instead of an error.
    @Query("""
        INSERT INTO farm_crops (farm_id, crop_id, tenant_id, created_at)
        VALUES (:farmId, :cropId, :tenantId, NOW())
        ON CONFLICT DO NOTHING
    """)
    suspend fun link(farmId: UUID, cropId: UUID, tenantId: UUID)

    /**
     * Which of these crop ids actually exist.
     *
     * Reads the `crops` reference table, which the crops module owns. That is a SQL join across a
     * module boundary, not a Kotlin import — the same thing FarmerR2dbcRepository already does with
     * `users`. Importing CropRepositoryPort instead would add a `users -> crops` edge that
     * ArchitectureRulesTest would reject until somebody baselined it, to answer one question.
     */
    @Query("SELECT id FROM crops WHERE id IN (:ids)")
    fun existingCropIds(ids: Collection<UUID>): Flow<UUID>
}

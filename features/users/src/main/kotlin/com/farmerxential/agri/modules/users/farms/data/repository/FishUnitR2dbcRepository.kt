package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FishUnitEntity
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FishUnitR2dbcRepository : CoroutineCrudRepository<FishUnitEntity, UUID> {

    suspend fun findByFarmId(farmId: UUID): FishUnitEntity?

    suspend fun deleteByFarmId(farmId: UUID)

    // farm_id is the PK and never null, so save() would always issue an UPDATE and quietly match
    // zero rows on a new pond. An explicit upsert says what is meant and works for both.
    @Query("""
        INSERT INTO fish_units (farm_id, tenant_id, culture_system, unit_count, unit_size,
                                stocking_quantity, production_stage, water_source, feed_type,
                                feed_affordability, species_other, created_at, updated_at)
        VALUES (:farmId, :tenantId, :cultureSystem, :unitCount, :unitSize,
                :stockingQuantity, :productionStage, :waterSource, :feedType,
                :feedAffordability, :speciesOther, NOW(), NOW())
        ON CONFLICT (farm_id) DO UPDATE SET
            culture_system    = EXCLUDED.culture_system,
            unit_count        = EXCLUDED.unit_count,
            unit_size         = EXCLUDED.unit_size,
            stocking_quantity = EXCLUDED.stocking_quantity,
            production_stage  = EXCLUDED.production_stage,
            water_source      = EXCLUDED.water_source,
            feed_type         = EXCLUDED.feed_type,
            feed_affordability = EXCLUDED.feed_affordability,
            species_other     = EXCLUDED.species_other,
            updated_at        = NOW()
    """)
    suspend fun upsert(
        farmId: UUID,
        tenantId: UUID,
        cultureSystem: String?,
        unitCount: Int?,
        unitSize: String?,
        stockingQuantity: Int?,
        productionStage: String?,
        waterSource: String?,
        feedType: String?,
        feedAffordability: String,
        speciesOther: String?
    )
}

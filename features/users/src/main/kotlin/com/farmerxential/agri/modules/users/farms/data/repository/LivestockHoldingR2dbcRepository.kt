package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.LivestockHoldingEntity
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface LivestockHoldingR2dbcRepository : CoroutineCrudRepository<LivestockHoldingEntity, UUID> {

    suspend fun findByFarmId(farmId: UUID): LivestockHoldingEntity?

    suspend fun deleteByFarmId(farmId: UUID)

    // Same reason as FishUnitR2dbcRepository.upsert: farm_id is the PK and never null.
    @Query("""
        INSERT INTO livestock_holdings (farm_id, tenant_id, housing_system, water_access,
                                        veterinary_access, recent_loss_count, recent_loss_cause,
                                        created_at, updated_at)
        VALUES (:farmId, :tenantId, :housingSystem, :waterAccess,
                :veterinaryAccess, :recentLossCount, :recentLossCause, NOW(), NOW())
        ON CONFLICT (farm_id) DO UPDATE SET
            housing_system    = EXCLUDED.housing_system,
            water_access      = EXCLUDED.water_access,
            veterinary_access = EXCLUDED.veterinary_access,
            recent_loss_count = EXCLUDED.recent_loss_count,
            recent_loss_cause = EXCLUDED.recent_loss_cause,
            updated_at        = NOW()
    """)
    suspend fun upsert(
        farmId: UUID,
        tenantId: UUID,
        housingSystem: String?,
        waterAccess: String?,
        veterinaryAccess: String?,
        recentLossCount: Int?,
        recentLossCause: String?
    )
}

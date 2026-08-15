package com.farmerxential.agri.modules.machinelearning.data.repository

import com.farmerxential.agri.modules.machinelearning.data.entity.FarmerPredictionEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmerPredictionR2dbcRepository : CoroutineCrudRepository<FarmerPredictionEntity, UUID> {

    fun findAllByTenantId(tenantId: UUID): Flow<FarmerPredictionEntity>

    fun findByFarmerId(farmerId: UUID): Flow<FarmerPredictionEntity>

    @Query("""
        SELECT * FROM farmer_predictions
        WHERE tenant_id = :tenantId AND status = :status
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findByTenantAndStatus(
        tenantId: UUID,
        status: String,
        limit: Int,
        offset: Int
    ): Flow<FarmerPredictionEntity>

    @Query("""
        SELECT AVG(confidence) FROM farmer_predictions
        WHERE tenant_id = :tenantId AND confidence IS NOT NULL
    """)
    suspend fun averageConfidenceByTenant(tenantId: UUID): Double?
}

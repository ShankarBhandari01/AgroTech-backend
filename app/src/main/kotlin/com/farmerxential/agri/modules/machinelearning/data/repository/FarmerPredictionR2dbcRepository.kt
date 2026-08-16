package com.farmerxential.agri.modules.machinelearning.data.repository

import com.farmerxential.agri.modules.machinelearning.data.entity.FarmerPredictionEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.data.r2dbc.repository.Modifying
import java.time.LocalDateTime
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

    /**
     * `status NOT IN (terminal)` rather than listing queued/running, deliberately: the table also
     * holds a legacy `pending` row from a vocabulary PredictionStatus no longer has, and a future
     * status would be stranded the same way. Naming what is FINISHED is stable; naming what is
     * in-flight is a list that goes out of date silently.
     *
     * Keyed on updated_at, not created_at, so a row the consumer is actively touching is not
     * reaped mid-flight.
     */
    @Modifying
    @Query("""
        UPDATE farmer_predictions
           SET status = 'failed', error_message = :reason, updated_at = now()
         WHERE status NOT IN ('completed', 'failed')
           AND updated_at < :cutoff
    """)
    suspend fun failStranded(cutoff: LocalDateTime, reason: String): Long
}

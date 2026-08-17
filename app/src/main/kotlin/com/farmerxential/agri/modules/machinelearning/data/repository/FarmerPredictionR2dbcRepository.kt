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

    /**
     * One farmer's assessment history, newest first, filtered and paged in the database.
     *
     * The `::text` / `::numeric` casts on the bind parameters are not decoration: the Postgres
     * R2DBC driver cannot infer a type for a NULL bind, and `:taskType IS NULL` without one fails
     * at execution with "could not determine data type". Casting states it.
     *
     * `tenant_id` is stated explicitly as well as being covered by RLS. The policy IS enforced —
     * the app connects as `agri_app`, which is neither superuser nor BYPASSRLS, verified by reading
     * zero rows under a foreign `app.tenant_id` — so this predicate is defence in depth, not the
     * boundary. It matches the sibling queries here (`findByTenantAndStatus`), and it keeps the
     * paging count honest if this is ever run under platform scope, where the policy opens up.
     *
     * A risk filter excludes rows with no score at all — a FALLBACK result carries no
     * `risk_score_percent`, so `(result->>'...')::numeric` is NULL and the comparison drops it.
     * That is intended: a degraded run is neither high risk nor low risk, and showing it under
     * either label would be inventing a reading the model never made.
     */
    @Query("""
        SELECT * FROM farmer_predictions
        WHERE farmer_id = :farmerId
          AND tenant_id = :tenantId
          AND (:taskType::text IS NULL OR task_type = :taskType)
          AND (:minRisk::numeric IS NULL OR (result->>'risk_score_percent')::numeric >= :minRisk)
          AND (:maxRisk::numeric IS NULL OR (result->>'risk_score_percent')::numeric < :maxRisk)
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findByFarmerFiltered(
        farmerId: UUID,
        tenantId: UUID,
        taskType: String?,
        minRisk: Double?,
        maxRisk: Double?,
        limit: Int,
        offset: Int
    ): Flow<FarmerPredictionEntity>

    /** Same predicate as [findByFarmerFiltered]; the two must be edited together. */
    @Query("""
        SELECT count(*) FROM farmer_predictions
        WHERE farmer_id = :farmerId
          AND tenant_id = :tenantId
          AND (:taskType::text IS NULL OR task_type = :taskType)
          AND (:minRisk::numeric IS NULL OR (result->>'risk_score_percent')::numeric >= :minRisk)
          AND (:maxRisk::numeric IS NULL OR (result->>'risk_score_percent')::numeric < :maxRisk)
    """)
    suspend fun countByFarmerFiltered(
        farmerId: UUID,
        tenantId: UUID,
        taskType: String?,
        minRisk: Double?,
        maxRisk: Double?
    ): Long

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

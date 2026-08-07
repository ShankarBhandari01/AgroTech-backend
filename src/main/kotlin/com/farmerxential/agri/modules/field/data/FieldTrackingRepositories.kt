package com.farmerxential.agri.modules.field.data

import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
interface WorkerShiftR2dbcRepository : CoroutineCrudRepository<WorkerShiftEntity, UUID> {

    /** The caller's open shift, if any. Backed by the partial unique index, so there is at most one. */
    @Query("SELECT * FROM worker_shifts WHERE user_id = :userId AND ended_at IS NULL")
    suspend fun findOpenByUserId(userId: UUID): WorkerShiftEntity?

    @Query(
        """
        UPDATE worker_shifts
           SET ended_at = now(),
               point_count = (SELECT count(*) FROM worker_locations WHERE shift_id = :shiftId)
         WHERE id = :shiftId AND ended_at IS NULL
        """
    )
    suspend fun closeShift(shiftId: UUID)

    @Query(
        """
        SELECT * FROM worker_shifts
         WHERE tenant_id = :tenantId AND user_id = :userId
         ORDER BY started_at DESC LIMIT :limit
        """
    )
    fun findRecentForUser(tenantId: UUID, userId: UUID, limit: Int): Flow<WorkerShiftEntity>
}

/**
 * Locations are written through DatabaseClient rather than a CoroutineCrudRepository: the table is
 * partitioned and has no single-column id, and ingest is a multi-row upsert with ON CONFLICT DO
 * NOTHING, which Spring Data's save() cannot express.
 */
@Repository
interface WorkerLocationQueryRepository {
    suspend fun insertBatch(rows: List<LocationRow>): Int
    fun findTrail(tenantId: UUID, userId: UUID, from: OffsetDateTime, to: OffsetDateTime): Flow<LocationRow>
}

data class LocationRow(
    val tenantId: UUID,
    val userId: UUID,
    val shiftId: UUID,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val speedMps: Float?,
    val headingDeg: Float?,
    val batteryPct: Short?,
    val recordedAt: OffsetDateTime
)

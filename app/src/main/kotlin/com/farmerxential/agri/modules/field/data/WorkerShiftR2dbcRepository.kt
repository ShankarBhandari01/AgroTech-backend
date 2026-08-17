package com.farmerxential.agri.modules.field.data

import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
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

    @Modifying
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

    /**
     * Closes shifts left open past the maximum duration — a dead battery, a lost phone, a
     * force-quit app. ended_at is set to the last fix actually recorded rather than now(), so an
     * abandoned shift does not claim hours the worker was not reporting; it falls back to the
     * start time when no fix was ever received.
     *
     * auto_closed distinguishes this from the worker ending their own shift, which matters when
     * the record is used to judge someone's day.
     */
    // @Modifying is what makes this DML. Without it Spring Data runs the statement as a
    // result-returning query, gets no rows back, and unboxing that null into Long throws
    // `Cannot invoke "java.lang.Number.longValue()"` — which is caught by the caller's
    // runCatching, so the sweep failed silently every hour and abandoned shifts stayed open.
    @Modifying
    @Query(
        """
        UPDATE worker_shifts s
           SET ended_at = COALESCE(
                   (SELECT max(recorded_at) FROM worker_locations WHERE shift_id = s.id),
                   s.started_at
               ),
               auto_closed = true,
               point_count = (SELECT count(*) FROM worker_locations WHERE shift_id = s.id)
         WHERE s.ended_at IS NULL
           AND s.started_at < :cutoff
        """
    )
    suspend fun closeAbandonedShifts(cutoff: OffsetDateTime): Long
}

package com.farmerxential.agri.modules.field.data

import kotlinx.coroutines.flow.Flow
import java.time.OffsetDateTime
import java.util.UUID
import com.farmerxential.agri.modules.field.domain.model.LocationRow

/**
 * Locations are written through DatabaseClient rather than a CoroutineCrudRepository: the table is
 * partitioned and has no single-column id, and ingest is a multi-row upsert with ON CONFLICT DO
 * NOTHING, which Spring Data's save() cannot express.
 *
 * Deliberately unannotated. This is a port; the bean is [WorkerLocationQueryRepositoryImpl], which
 * carries the @Repository. Putting the stereotype here too is what made the IDE report two
 * candidates of this type — no other port in the codebase is annotated, for the same reason.
 */
interface WorkerLocationQueryRepository {
    suspend fun insertBatch(rows: List<LocationRow>): Int
    fun findTrail(tenantId: UUID, userId: UUID, from: OffsetDateTime, to: OffsetDateTime): Flow<LocationRow>

    /**
     * Metres from (lat, lng) to the closest fix in the window, or null when the window holds none.
     *
     * Separate from [findTrail] because the caller wants one number: the trail itself is never
     * looked at, and a busy shift is thousands of rows to move for a minimum.
     */
    suspend fun nearestFixDistanceMeters(
        tenantId: UUID,
        userId: UUID,
        from: OffsetDateTime,
        to: OffsetDateTime,
        lat: Double,
        lng: Double,
    ): Double?
}

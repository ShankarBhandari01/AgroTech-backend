package com.farmerxential.agri.modules.field.data

import kotlinx.coroutines.flow.Flow
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID
import com.farmerxential.agri.modules.field.domain.model.LocationRow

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

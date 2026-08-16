package com.farmerxential.agri.modules.field.domain.port

import com.farmerxential.agri.modules.field.domain.model.LocationRow
import kotlinx.coroutines.flow.Flow
import java.time.OffsetDateTime
import java.util.UUID

interface WorkerLocationRepositoryPort {
    suspend fun insertBatch(rows: List<LocationRow>): Int
    fun findTrail(tenantId: UUID, userId: UUID, from: OffsetDateTime, to: OffsetDateTime): Flow<LocationRow>
}

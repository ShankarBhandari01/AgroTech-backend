package com.farmerxential.agri.modules.field.data

import com.farmerxential.agri.modules.field.domain.model.LocationRow
import com.farmerxential.agri.modules.field.domain.port.WorkerLocationRepositoryPort
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

/** LocationRow is already a plain value shape, so this only rebinds the type, not the data. */
@Component
class WorkerLocationRepositoryAdapter(
    private val repository: WorkerLocationQueryRepository,
) : WorkerLocationRepositoryPort {
    override suspend fun insertBatch(rows: List<LocationRow>): Int = repository.insertBatch(rows)
    override fun findTrail(tenantId: UUID, userId: UUID, from: OffsetDateTime, to: OffsetDateTime): Flow<LocationRow> =
        repository.findTrail(tenantId, userId, from, to)
}

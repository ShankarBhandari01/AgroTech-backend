package com.farmerxential.agri.modules.field.data

import com.farmerxential.agri.modules.field.domain.model.WorkerShift
import com.farmerxential.agri.modules.field.domain.port.WorkerShiftRepositoryPort
import kotlinx.coroutines.flow.firstOrNull
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

@Component
class WorkerShiftRepositoryAdapter(
    private val repository: WorkerShiftR2dbcRepository,
) : WorkerShiftRepositoryPort {

    override suspend fun findOpenByUserId(userId: UUID): WorkerShift? =
        repository.findOpenByUserId(userId)?.toDomain()

    override suspend fun findById(shiftId: UUID): WorkerShift? =
        repository.findById(shiftId)?.toDomain()

    override suspend fun save(shift: WorkerShift): WorkerShift =
        repository.save(
            WorkerShiftEntity(
                shiftId = shift.shiftId,
                tenantId = shift.tenantId,
                userId = shift.userId,
                startedAt = shift.startedAt,
                endedAt = shift.endedAt,
                pointCount = shift.pointCount,
                // Client-assigned natural key, so Spring Data must be told this is an INSERT.
            ).apply { isNewRecord = true }
        ).toDomain()

    override suspend fun closeShift(shiftId: UUID) = repository.closeShift(shiftId)

    override suspend fun closeAbandonedShifts(cutoff: OffsetDateTime): Long =
        repository.closeAbandonedShifts(cutoff)

    private fun WorkerShiftEntity.toDomain() = WorkerShift(
        shiftId = shiftId,
        tenantId = tenantId,
        userId = userId,
        startedAt = startedAt,
        endedAt = endedAt,
        pointCount = pointCount,
    )
}

package com.farmerxential.agri.modules.field.domain.port

import com.farmerxential.agri.modules.field.domain.model.WorkerShift
import java.time.OffsetDateTime
import java.util.UUID

interface WorkerShiftRepositoryPort {
    suspend fun findOpenByUserId(userId: UUID): WorkerShift?
    suspend fun findById(shiftId: UUID): WorkerShift?
    suspend fun save(shift: WorkerShift): WorkerShift
    suspend fun closeShift(shiftId: UUID)
    /** @return how many shifts were auto-closed, which the retention job logs. */
    suspend fun closeAbandonedShifts(cutoff: OffsetDateTime): Long
}

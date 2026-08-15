package com.farmerxential.agri.modules.field.domain.port

import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Repository
import java.util.UUID
import com.farmerxential.agri.modules.field.domain.model.ShiftFilters
import com.farmerxential.agri.modules.field.domain.model.ShiftSummaryRow

@Repository
interface ShiftQueryRepository {
    /**
     * Pages over WORKERS, not shift rows. Paginating the rows would split one worker's shifts
     * across pages, which makes a per-worker total meaningless — the number a performance view
     * exists to show.
     */
    suspend fun countWorkers(tenantId: UUID, f: ShiftFilters): Long
    fun listShiftsForWorkerPage(tenantId: UUID, f: ShiftFilters, limit: Int, offset: Int): Flow<ShiftSummaryRow>
}

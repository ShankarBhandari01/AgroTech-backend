package com.farmerxential.agri.modules.field.domain

import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.LivePosition
import com.farmerxential.agri.modules.field.dto.ShiftResponse
import com.farmerxential.agri.modules.field.dto.WorkerShiftGroup
import java.time.OffsetDateTime
import java.util.UUID

interface FieldTrackingService {
    suspend fun startShift(tenantIdStr: String, userId: UUID): ShiftResponse
    suspend fun endShift(tenantIdStr: String, userId: UUID): ShiftResponse
    suspend fun currentShift(userId: UUID): ShiftResponse?
    suspend fun ingest(tenantIdStr: String, userId: UUID, fixes: List<LocationFix>): Int
    suspend fun livePositions(tenantIdStr: String): List<LivePosition>

    /** Tenant-wide shift history grouped by worker, paged over workers, for the management screen. */
    suspend fun listShifts(
        tenantIdStr: String,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        openOnly: Boolean,
        minMinutes: Long?,
        search: String?,
        page: Int,
        limit: Int
    ): com.farmerxential.agri.core.dto.PagedResponse<WorkerShiftGroup>
    suspend fun trail(tenantIdStr: String, userId: UUID, from: OffsetDateTime, to: OffsetDateTime): List<LocationFix>
}

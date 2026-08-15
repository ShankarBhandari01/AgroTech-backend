package com.farmerxential.agri.modules.field.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.LivePosition
import com.farmerxential.agri.modules.field.dto.WorkerShiftGroup
import com.farmerxential.agri.core.dto.PagedResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Field Tracking (Admin)", description = "Tenant-wide live positions and worker trails")
@RequestMapping("/admin-dashboard/field")
@PreAuthorize(Authz.FIELD_TRACKING_READ)
interface AdminFieldTrackingApi {

    @Operation(summary = "Live positions of on-shift workers in the caller's tenant")
    @GetMapping("/live")
    suspend fun livePositions(user: CurrentUser): ApiResponse<List<LivePosition>>

    // Paged over WORKERS, not shift rows: a per-worker total is meaningless if that worker's
    // shifts are split across pages, and the totals are the point of a performance view.
    @Operation(summary = "Shifts grouped by worker — the management view")
    @GetMapping("/shifts")
    suspend fun listShifts(
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(defaultValue = "false") openOnly: Boolean,
        /** "Time spent" filter: only workers with a shift at least this long. */
        @RequestParam(required = false) minMinutes: Long?,
        /** Matches worker name or email. */
        @RequestParam(required = false) search: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int,
        user: CurrentUser
    ): ApiResponse<PagedResponse<WorkerShiftGroup>>

    @Operation(summary = "One worker's recorded trail over a time window")
    @GetMapping("/workers/{userId}/trail")
    suspend fun workerTrail(
        @PathVariable userId: UUID,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        user: CurrentUser
    ): ApiResponse<List<LocationFix>>
}

package com.farmerxential.agri.modules.field.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.field.dto.LocationBatchRequest
import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.LivePosition
import com.farmerxential.agri.modules.field.dto.ShiftResponse
import com.farmerxential.agri.modules.field.dto.WorkerShiftGroup
import com.farmerxential.agri.core.dto.PagedResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * Field tracking, split deliberately across two request mappings.
 *
 * Routes under `/field` are SELF-service: a worker starting their own shift and reporting their
 * own position. They carry no permission because the caller can only ever act on themselves — the
 * user id comes from the JWT, never from the request body, so there is nothing to escalate.
 *
 * Routes under `/admin-dashboard/field` read OTHER people's whereabouts and are gated on
 * [Authz.FIELD_TRACKING_READ] plus an audit-log entry per view.
 */
@Tag(name = "Field Tracking", description = "Extension-worker shifts and location reporting")
interface FieldTrackingApi {

    @Operation(summary = "Start an on-duty shift (idempotent — returns the open shift if one exists)")
    @PostMapping("/field/shifts/start")
    suspend fun startShift(user: CurrentUser): ApiResponse<ShiftResponse>

    @Operation(summary = "End the caller's open shift and clear their live position")
    @PostMapping("/field/shifts/stop")
    suspend fun stopShift(user: CurrentUser): ApiResponse<ShiftResponse>

    @Operation(summary = "The caller's currently open shift, if any")
    @GetMapping("/field/shifts/current")
    suspend fun currentShift(user: CurrentUser): ApiResponse<ShiftResponse?>

    // Batch, because the device buffers to local storage while offline and flushes when it can.
    // Replaying a batch is safe: ON CONFLICT DO NOTHING against (user_id, recorded_at).
    @Operation(summary = "Report a batch of location fixes for the caller's open shift")
    @PostMapping("/field/locations")
    suspend fun reportLocations(
        @Valid @RequestBody request: LocationBatchRequest,
        user: CurrentUser
    ): ApiResponse<Map<String, Int>>

    @Operation(summary = "The caller's own trail — no permission required to see where you were")
    @GetMapping("/field/me/trail")
    suspend fun myTrail(
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        user: CurrentUser
    ): ApiResponse<List<LocationFix>>
}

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

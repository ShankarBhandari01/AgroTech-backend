package com.farmerxential.agri.modules.field.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.contracts.observability.ActivityRecorder
import com.farmerxential.agri.modules.field.controller.AdminFieldTrackingApi
import com.farmerxential.agri.modules.field.domain.FieldTrackingService
import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.LivePosition
import com.farmerxential.agri.modules.field.dto.WorkerShiftGroup
import com.farmerxential.agri.core.dto.PagedResponse
import org.slf4j.LoggerFactory
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime
import java.util.UUID

@RestController
class AdminFieldTrackingController(
    private val fieldTrackingService: FieldTrackingService,
    private val activityRecorder: ActivityRecorder
) : AdminFieldTrackingApi {

    private val logger = LoggerFactory.getLogger(AdminFieldTrackingController::class.java)

    override suspend fun livePositions(user: CurrentUser): ApiResponse<List<LivePosition>> {
        val positions = fieldTrackingService.livePositions(user.tenantId)
        // Not audited per view: the live map polls, and one row every few seconds per open admin
        // tab would drown the audit log and make the entries that matter unfindable. Reading an
        // INDIVIDUAL's history is the accountable act, and that is audited below.
        return ApiResponse(success = true, message = "Live positions retrieved.", data = positions)
    }

    override suspend fun listShifts(
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(defaultValue = "false") openOnly: Boolean,
        @RequestParam(required = false) minMinutes: Long?,
        @RequestParam(required = false) search: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int,
        user: CurrentUser
    ): ApiResponse<PagedResponse<WorkerShiftGroup>> {
        // Not audited per call, unlike a trail view: this is aggregate roster information — who was
        // on duty and for how long — not a reconstruction of one person's movements. Auditing a
        // screen that lists everyone would bury the individual look-ups that actually matter.
        val result = fieldTrackingService.listShifts(
            user.tenantId,
            from?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() },
            to?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() },
            openOnly, minMinutes, search, page, limit,
        )
        return ApiResponse(success = true, message = "Shifts retrieved.", data = result)
    }

    override suspend fun workerTrail(
        @PathVariable userId: UUID,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        user: CurrentUser
    ): ApiResponse<List<LocationFix>> {
        val (start, end) = parseWindow(from, to)
        val trail = fieldTrackingService.trail(user.tenantId, userId, start, end)

        // Who looked at whose movements. Best-effort: never deny a legitimate read.
        try {
            activityRecorder.record(
                tenantId = user.tenantId,
                userId = user.userId,
                action = "FIELD_TRAIL_VIEW",
                resource = "field/workers/$userId/trail",
                resourceId = userId.toString(),
                status = "SUCCESS",
                ipAddress = null,
                userAgent = null,
                actionType = null,
                entityType = null,
            )
        } catch (e: Exception) {
            logger.warn("Failed to audit trail view of $userId by ${user.userId}: ${e.message}")
        }

        return ApiResponse(success = true, message = "Trail retrieved.", data = trail)
    }
}

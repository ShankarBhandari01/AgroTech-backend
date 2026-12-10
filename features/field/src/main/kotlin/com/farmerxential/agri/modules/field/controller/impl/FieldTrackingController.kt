package com.farmerxential.agri.modules.field.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.field.controller.FieldTrackingApi
import com.farmerxential.agri.modules.field.domain.FieldTrackingService
import com.farmerxential.agri.modules.field.dto.LocationBatchRequest
import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.ShiftResponse
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.*
import java.time.OffsetDateTime

@RestController
class FieldTrackingController(
    private val fieldTrackingService: FieldTrackingService
) : FieldTrackingApi {

    override suspend fun startShift(user: CurrentUser): ApiResponse<ShiftResponse> =
        ApiResponse(
            success = true,
            message = "Shift started.",
            data = fieldTrackingService.startShift(user.tenantId, user.userId)
        )

    override suspend fun stopShift(user: CurrentUser): ApiResponse<ShiftResponse> =
        ApiResponse(
            success = true,
            message = "Shift ended. Live position cleared.",
            data = fieldTrackingService.endShift(user.tenantId, user.userId)
        )

    override suspend fun currentShift(user: CurrentUser): ApiResponse<ShiftResponse?> =
        ApiResponse(
            success = true,
            message = "Current shift retrieved.",
            data = fieldTrackingService.currentShift(user.userId)
        )

    override suspend fun reportLocations(
        @Valid @RequestBody request: LocationBatchRequest,
        user: CurrentUser
    ): ApiResponse<Map<String, Int>> {
        // userId comes from the JWT, never the body — a worker can only ever report their own
        // position, so there is no target to tamper with.
        val written = fieldTrackingService.ingest(user.tenantId, user.userId, request.batch)
        return ApiResponse(
            success = true,
            // Reporting accepted vs written lets the client distinguish "you already sent these"
            // from "rejected as implausible" without another round trip.
            message = "Accepted ${request.batch.size} fixes, stored $written.",
            data = mapOf("received" to request.batch.size, "stored" to written)
        )
    }

    override suspend fun myTrail(
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        user: CurrentUser
    ): ApiResponse<List<LocationFix>> {
        val (start, end) = parseWindow(from, to)
        return ApiResponse(
            success = true,
            message = "Trail retrieved.",
            data = fieldTrackingService.trail(user.tenantId, user.userId, start, end)
        )
    }
}

/**
 * Defaults to the last 24 hours. Bounded to 31 days because an unbounded window over a partitioned
 * table with 90 days of fixes would scan every partition and stream millions of rows to a browser.
 */
internal fun parseWindow(from: String?, to: String?): Pair<OffsetDateTime, OffsetDateTime> {
    val end = to?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() } ?: OffsetDateTime.now()
    val start = from?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() } ?: end.minusDays(1)
    require(!start.isAfter(end)) { "'from' must be before 'to'" }
    require(start.isAfter(end.minusDays(31))) { "Window must be 31 days or less" }
    return start to end
}

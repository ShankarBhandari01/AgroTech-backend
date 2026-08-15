package com.farmerxential.agri.modules.field.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.field.dto.LocationBatchRequest
import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.ShiftResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.*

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

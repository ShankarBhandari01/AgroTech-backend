package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.service.DeviceSessionInfo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

@Tag(name = "Admin Session Management", description = "Admin-wide active session monitoring and user session revocation")
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
interface AdminSessionApi {

    @Operation(summary = "Get all active sessions across system")
    @GetMapping("/sessions")
    suspend fun getActiveSessions(): ApiResponse<List<DeviceSessionInfo>>

    @Operation(summary = "Revoke every session for a user (admin force-logout). Cannot target yourself.")
    @DeleteMapping("/sessions/{userId}")
    suspend fun revokeSession(
        @PathVariable userId: String,
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<Nothing>

    @Operation(summary = "Get list of online user IDs")
    @GetMapping("/online")
    suspend fun getOnlineUsers(): ApiResponse<List<String>>
}

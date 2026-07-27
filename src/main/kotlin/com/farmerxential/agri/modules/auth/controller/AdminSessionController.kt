package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.service.SessionService
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

/** Mirrors Nest's admin-only SessionController, mounted at /admin-dashboard. */
@RestController
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class AdminSessionController(
    private val sessionService: SessionService
) {

    @GetMapping("/sessions")
    suspend fun getActiveSessions(): ApiResponse<List<UserSessionInfo>> {
        return ApiResponse(
            success = true,
            message = "Active sessions retrieved successfully.",
            data = sessionService.getActiveSessions()
        )
    }

    @DeleteMapping("/sessions/{userId}")
    suspend fun revokeSession(@PathVariable userId: String): ApiResponse<Nothing> {
        sessionService.revokeSession(userId)
        return ApiResponse(success = true, message = "Session revoked successfully.")
    }

    @GetMapping("/online")
    suspend fun getOnlineUsers(): ApiResponse<List<String>> {
        return ApiResponse(
            success = true,
            message = "Online users retrieved successfully.",
            data = sessionService.getOnlineUserIds()
        )
    }
}

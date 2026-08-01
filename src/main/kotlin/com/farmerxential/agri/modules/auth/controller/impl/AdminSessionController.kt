package com.farmerxential.agri.modules.auth.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.controller.AdminSessionApi
import com.farmerxential.agri.modules.auth.service.DeviceSessionInfo
import com.farmerxential.agri.modules.auth.service.DeviceSessionService
import org.springframework.web.bind.annotation.*

@RestController
class AdminSessionController(
    private val deviceSessionService: DeviceSessionService
) : AdminSessionApi {

    override suspend fun getActiveSessions(): ApiResponse<List<DeviceSessionInfo>> {
        return ApiResponse(
            success = true,
            message = "Active sessions retrieved successfully.",
            data = deviceSessionService.getAllActiveSessions()
        )
    }

    // {userId} here is the target user whose sessions are force-revoked — kills every device
    // session that user holds (admin logout).
    override suspend fun revokeSession(@PathVariable userId: String): ApiResponse<Nothing> {
        deviceSessionService.revokeAllSessionsForUser(userId)
        return ApiResponse(success = true, message = "Session revoked successfully.")
    }

    override suspend fun getOnlineUsers(): ApiResponse<List<String>> {
        return ApiResponse(
            success = true,
            message = "Online users retrieved successfully.",
            data = deviceSessionService.getOnlineUserIds()
        )
    }
}

package com.farmerxential.agri.modules.auth.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.controller.AdminSessionApi
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import com.farmerxential.agri.modules.auth.service.SessionService
import org.springframework.web.bind.annotation.*

@RestController
class AdminSessionController(
    private val sessionService: SessionService
) : AdminSessionApi {

    override suspend fun getActiveSessions(): ApiResponse<List<UserSessionInfo>> {
        return ApiResponse(
            success = true,
            message = "Active sessions retrieved successfully.",
            data = sessionService.getActiveSessions()
        )
    }

    override suspend fun revokeSession(@PathVariable userId: String): ApiResponse<Nothing> {
        sessionService.revokeSession(userId)
        return ApiResponse(success = true, message = "Session revoked successfully.")
    }

    override suspend fun getOnlineUsers(): ApiResponse<List<String>> {
        return ApiResponse(
            success = true,
            message = "Online users retrieved successfully.",
            data = sessionService.getOnlineUserIds()
        )
    }
}

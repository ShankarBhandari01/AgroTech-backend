package com.farmerxential.agri.modules.auth.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.controller.AdminSessionApi
import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionInfo
import com.farmerxential.agri.modules.auth.domain.usecase.OnlineUserInfo
import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionService
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.annotation.*

@RestController
class AdminSessionController(
    private val deviceSessionService: DeviceSessionService
) : AdminSessionApi {

    override suspend fun getActiveSessions(
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<List<DeviceSessionInfo>> {
        return ApiResponse(
            success = true,
            message = "Active sessions retrieved successfully.",
            data = deviceSessionService.getAllActiveSessions(user.tenantId)
        )
    }

    // {userId} here is the target user whose sessions are force-revoked — kills every device
    // session that user holds (admin logout).
    override suspend fun revokeSession(
        @PathVariable userId: String,
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<Nothing> {
        // This revokes EVERY session the target holds, so aiming it at yourself is an immediate
        // self-logout with no confirmation step. Use POST /auth/logout to end your own session, or
        // DELETE /auth/sessions to drop your other devices while keeping this one.
        if (userId.equals(user.userId.toString(), ignoreCase = true)) {
            throw AccessDeniedException("You cannot revoke your own session here — use logout instead.")
        }
        deviceSessionService.revokeAllSessionsForUser(userId)
        return ApiResponse(success = true, message = "Session revoked successfully.")
    }

    override suspend fun getOnlineUsers(
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<List<String>> {
        return ApiResponse(
            success = true,
            message = "Online users retrieved successfully.",
            data = deviceSessionService.getOnlineUserIds(user.tenantId)
        )
    }

    override suspend fun getOnlineUserDetails(
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<List<OnlineUserInfo>> {
        return ApiResponse(
            success = true,
            message = "Online users retrieved successfully.",
            data = deviceSessionService.getOnlineUsers(user.tenantId)
        )
    }
}

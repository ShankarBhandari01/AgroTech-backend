package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionInfo
import com.farmerxential.agri.modules.auth.domain.usecase.OnlineUserInfo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*

@Tag(name = "Admin Session Management", description = "Admin-wide active session monitoring and user session revocation")
@RequestMapping("/admin-dashboard")
@PreAuthorize(Authz.SESSIONS_ADMIN)
interface AdminSessionApi {

    // Tenant-scoped, not "across system": the Redis key namespace is global, so these used to
    // expose every tenant's sessions and presence to any admin.
    @Operation(summary = "Get all active sessions in the caller's tenant")
    @GetMapping("/sessions")
    suspend fun getActiveSessions(
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<List<DeviceSessionInfo>>

    @Operation(summary = "Revoke every session for a user (admin force-logout). Cannot target yourself.")
    @DeleteMapping("/sessions/{userId}")
    suspend fun revokeSession(
        @PathVariable userId: String,
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<Nothing>

    // Kept returning bare ids: the directory's presence dot does `onlineUsers.includes(id)`.
    @Operation(summary = "Get list of online user IDs in the caller's tenant")
    @GetMapping("/online")
    suspend fun getOnlineUsers(
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<List<String>>

    @Operation(summary = "Get online users with identity and device detail (admin Online tab)")
    @GetMapping("/online/users")
    suspend fun getOnlineUserDetails(
        user: com.farmerxential.agri.core.security.CurrentUser
    ): ApiResponse<List<OnlineUserInfo>>
}

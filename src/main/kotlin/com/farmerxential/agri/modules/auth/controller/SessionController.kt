package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.enums.springAuthority
import com.farmerxential.agri.modules.auth.service.SessionService
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException

/**
 * Self-service session endpoints — scoped to the caller's own session unless they hold an admin
 * role. A caller may not read or revoke another user's session just by guessing their UUID (the
 * original version of this controller had no auth check at all: any request, authenticated or
 * not, could pass any userId here and read or force-logout that user). Admin-wide session
 * management (list every active session, revoke any user's session, list online users) lives
 * separately in AdminSessionController at /admin-dashboard, matching Nest's split between
 * AuthController's self-service /auth/sessions and its own dedicated admin SessionController.
 */
@RestController
@RequestMapping("/sessions")
@PreAuthorize("isAuthenticated()")
class SessionController(
    private val sessionService: SessionService
) {

    @GetMapping("/{userId}")
    suspend fun getSession(
        @AuthenticationPrincipal jwt: Jwt,
        authentication: Authentication,
        @PathVariable userId: String
    ): ApiResponse<UserSessionInfo> {
        requireOwnershipOrAdmin(jwt.subject, authentication, userId)
        val session = sessionService.getSession(userId)
        return ApiResponse(
            success = session != null,
            message = if (session != null) "Active session found" else "No active session",
            data = session
        )
    }

    @DeleteMapping("/{userId}")
    suspend fun revokeSession(
        @AuthenticationPrincipal jwt: Jwt,
        authentication: Authentication,
        @PathVariable userId: String
    ): ApiResponse<Boolean> {
        requireOwnershipOrAdmin(jwt.subject, authentication, userId)
        val revoked = sessionService.revokeSession(userId)
        return ApiResponse(
            success = true,
            message = if (revoked) "Session revoked successfully" else "No active session to revoke",
            data = revoked
        )
    }

    private fun requireOwnershipOrAdmin(
        callerUserId: String,
        authentication: Authentication,
        targetUserId: String
    ) {
        if (callerUserId == targetUserId) return
        val isAdmin = authentication.authorities.any {
            it.authority == RoleEnum.ADMIN.springAuthority || it.authority == RoleEnum.SUPER_ADMIN.springAuthority
        }
        if (!isAdmin) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access another user's session")
        }
    }
}

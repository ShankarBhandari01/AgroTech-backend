package com.farmerxential.agri.modules.auth.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.enums.springAuthority
import com.farmerxential.agri.modules.auth.controller.SessionApi
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import com.farmerxential.agri.modules.auth.service.SessionService
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException

@RestController
class SessionController(
    private val sessionService: SessionService
) : SessionApi {

    override suspend fun getSession(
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

    override suspend fun revokeSession(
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

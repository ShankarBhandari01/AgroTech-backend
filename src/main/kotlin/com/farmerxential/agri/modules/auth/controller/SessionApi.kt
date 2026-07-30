package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.Authentication
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*

@Tag(name = "Self-Service User Sessions", description = "Self-service session inspection and revocation for logged in users")
@RequestMapping("/sessions")
@PreAuthorize("isAuthenticated()")
interface SessionApi {

    @Operation(summary = "Get user session status by user ID")
    @GetMapping("/{userId}")
    suspend fun getSession(
        @AuthenticationPrincipal jwt: Jwt,
        authentication: Authentication,
        @PathVariable userId: String
    ): ApiResponse<UserSessionInfo>

    @Operation(summary = "Revoke user session by user ID")
    @DeleteMapping("/{userId}")
    suspend fun revokeSession(
        @AuthenticationPrincipal jwt: Jwt,
        authentication: Authentication,
        @PathVariable userId: String
    ): ApiResponse<Boolean>
}

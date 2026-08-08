package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.tenant.dto.request.TenantSignupRequest
import com.farmerxential.agri.modules.tenant.dto.request.TenantSignupResponse
import com.farmerxential.agri.modules.auth.dto.response.CurrentUserResponse
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.service.DeviceSessionInfo
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ServerWebExchange

@Tag(name = "Authentication & User Sessions", description = "Authentication, registration, JWT refresh, profile retrieval, and session management operations")
@RequestMapping("/auth")
interface AuthApi {

    @Operation(summary = "Get current authenticated user profile")
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    suspend fun getMe(@AuthenticationPrincipal jwt: Jwt): ApiResponse<CurrentUserResponse>

    @Operation(summary = "User login and JWT token minting")
    @PostMapping("/login")
    suspend fun login(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: LoginRequest,
        exchange: ServerWebExchange
    ): ApiResponse<LoginResponse>

    @Operation(summary = "Refresh JWT access token")
    @PostMapping("/refresh")
    suspend fun refresh(exchange: ServerWebExchange): ApiResponse<RefreshTokenResponse>

    // Public organisation sign-up. Replaces the old /auth/register, which took its tenant from the
    // X-Tenant header and therefore dropped anonymous visitors into whichever tenant that named.
    // A user has no meaning outside an organisation, so the organisation is what registers.
    @Operation(summary = "Register an organisation (creates it PENDING approval)")
    @PostMapping("/tenant-signup")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun tenantSignup(
        @Valid @RequestBody request: TenantSignupRequest
    ): ApiResponse<TenantSignupResponse>

    @Operation(summary = "Redeem an activation or password-reset link and set a password")
    @PostMapping("/activate")
    suspend fun activate(
        @Valid @RequestBody request: com.farmerxential.agri.modules.auth.dto.request.ActivateAccountRequest
    ): ApiResponse<com.farmerxential.agri.modules.auth.dto.request.ActivateAccountResponse>

    @Operation(summary = "Logout user and revoke active session")
    @PostMapping("/logout")
    suspend fun logout(exchange: ServerWebExchange): ApiResponse<Nothing>

    @Operation(summary = "Get user active device sessions")
    @GetMapping("/sessions")
    @PreAuthorize("isAuthenticated()")
    suspend fun getSessions(@AuthenticationPrincipal jwt: Jwt): ApiResponse<List<DeviceSessionInfo>>

    @Operation(summary = "Revoke specific device session")
    @DeleteMapping("/sessions/{id}")
    @PreAuthorize("isAuthenticated()")
    suspend fun revokeOneSession(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: String
    ): ApiResponse<Boolean>

    @Operation(summary = "Revoke all other device sessions except current")
    @DeleteMapping("/sessions")
    @PreAuthorize("isAuthenticated()")
    suspend fun revokeAllOtherSessions(@AuthenticationPrincipal jwt: Jwt): ApiResponse<Nothing>
}

package com.farmerxential.agri.modules.auth.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.auth.dto.response.CurrentUserResponse
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.service.DeviceSessionInfo
import com.farmerxential.agri.modules.auth.service.DeviceSessionService
import com.farmerxential.agri.modules.auth.service.LoginMeta
import com.farmerxential.agri.modules.auth.service.SessionService
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.usecases.GetCurrentUserUseCase
import com.farmerxential.agri.modules.auth.usecases.LoginUseCase
import com.farmerxential.agri.modules.auth.usecases.RefreshTokenUseCase
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.shared.constants.HttpConstants
import jakarta.validation.Valid
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import java.time.Duration

@RestController
@RequestMapping("/auth")
class AuthController(
    private val sessionService: SessionService,
    private val deviceSessionService: DeviceSessionService,
    private val authUseCase: LoginUseCase,
    private val refreshTokenUseCase: RefreshTokenUseCase,
    private val registerUserUseCase: RegisterUserUseCase,
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val jwtTokenProvider: JwtTokenProvider,
    @Value("\${app.security.cookie-secure:true}") private val cookieSecure: Boolean
) {

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    suspend fun getMe(@AuthenticationPrincipal jwt: Jwt): ApiResponse<CurrentUserResponse> {
        val user = try {
            getCurrentUserUseCase.execute(jwt.subject)
        } catch (e: IllegalArgumentException) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, e.message)
        }

        return ApiResponse(
            success = true,
            message = "Current user fetched successfully",
            data = user
        )
    }

    @PostMapping("/login")
    suspend fun login(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: LoginRequest,
        exchange: ServerWebExchange
    ): ApiResponse<LoginResponse> {
        val meta = LoginMeta(
            userAgent = exchange.request.headers.getFirst("User-Agent") ?: "Unknown Device",
            ipAddress = exchange.request.remoteAddress?.address?.hostAddress ?: "Unknown IP"
        )
        val result = authUseCase.execute(request, tenantId, meta)
        val sessionId = jwtTokenProvider.getSessionIdFromToken(result.token)

        exchange.response.addCookie(buildAccessTokenCookie(result.token))
        exchange.response.addCookie(buildRefreshTokenCookie(sessionId, result.refreshToken))

        return ApiResponse(
            success = true,
            message = "Authentication successful",
            data = result
        )
    }

    @PostMapping("/refresh")
    suspend fun refresh(exchange: ServerWebExchange): ApiResponse<RefreshTokenResponse> {
        val refreshCookie = exchange.request.cookies.getFirst(HttpConstants.REFRESH_COOKIE_NAME)?.value
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token is missing")

        // Cookie value is "sessionId.presentedToken" — the sessionId prefix identifies WHICH
        // device session this refresh token belongs to (previously this was a userId prefix,
        // back when there was only one refresh-token slot per user, not per device/session).
        val (sessionId, presentedToken) = refreshCookie.split(".", limit = 2).let {
            if (it.size != 2) throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Malformed refresh token")
            it[0] to it[1]
        }

        val result = try {
            refreshTokenUseCase.execute(sessionId, presentedToken)
        } catch (e: IllegalArgumentException) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, e.message)
        }

        exchange.response.addCookie(buildAccessTokenCookie(result.token))
        // sessionId itself doesn't change across a rotation, only the token does.
        exchange.response.addCookie(buildRefreshTokenCookie(sessionId, result.refreshToken))

        return ApiResponse(
            success = true,
            message = "Token refreshed successfully",
            data = result
        )
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun register(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: RegisterUserRequest<*>
    ): ApiResponse<User> {
        val user = registerUserUseCase.execute(request, tenantId)
        return ApiResponse(
            success = true,
            message = "User registered successfully",
            data = user
        )
    }

    @PostMapping("/logout")
    suspend fun logout(exchange: ServerWebExchange): ApiResponse<Nothing> {
        val refreshCookie = exchange.request.cookies.getFirst(HttpConstants.REFRESH_COOKIE_NAME)?.value
        val sessionId = refreshCookie?.split(".", limit = 2)?.getOrNull(0)
        if (sessionId != null) {
            // Ends only THIS session, not every device the user is logged in on — the whole
            // point of the per-device session model. The old, single-slot-per-user revocation is
            // also still called here (best-effort) so the admin-wide session view stays
            // consistent with the old semantics for whichever tenant/admin screens still read it.
            deviceSessionService.revokeSession(sessionId)
            val userId = deviceSessionService.getUserIdForSession(sessionId)
            if (userId != null) {
                sessionService.revokeSession(userId)
            }
        }

        exchange.response.addCookie(expireCookie(HttpConstants.ACCESS_COOKIE_NAME))
        exchange.response.addCookie(expireCookie(HttpConstants.REFRESH_COOKIE_NAME))

        return ApiResponse(
            success = true,
            message = "Logged out successfully"
        )
    }

    // --- Self-service, per-device session management (mirrors Nest's AuthController
    // /auth/sessions* routes) — genuinely multi-device, distinct from the admin-wide
    // /admin-dashboard/sessions view and the earlier userId-keyed /sessions/{userId} controller. ---

    @GetMapping("/sessions")
    @PreAuthorize("isAuthenticated()")
    suspend fun getSessions(@AuthenticationPrincipal jwt: Jwt): ApiResponse<List<DeviceSessionInfo>> {
        val currentSessionId = jwt.getClaimAsString("sessionId")
        val sessions = deviceSessionService.getUserSessions(jwt.subject, currentSessionId)
        return ApiResponse(
            success = true,
            message = "Active sessions retrieved successfully.",
            data = sessions
        )
    }

    @DeleteMapping("/sessions/{id}")
    @PreAuthorize("isAuthenticated()")
    suspend fun revokeOneSession(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: String
    ): ApiResponse<Boolean> {
        val revoked = deviceSessionService.revokeSessionForUser(jwt.subject, id)
        return ApiResponse(
            success = true,
            message = if (revoked) "Session revoked successfully." else "Session not found or could not be revoked.",
            data = revoked
        )
    }

    @DeleteMapping("/sessions")
    @PreAuthorize("isAuthenticated()")
    suspend fun revokeAllOtherSessions(@AuthenticationPrincipal jwt: Jwt): ApiResponse<Nothing> {
        val currentSessionId = jwt.getClaimAsString("sessionId")
        deviceSessionService.revokeAllOtherSessions(jwt.subject, currentSessionId)
        return ApiResponse(
            success = true,
            message = "All other sessions revoked successfully."
        )
    }

    private fun buildAccessTokenCookie(token: String): ResponseCookie =
        ResponseCookie.from(HttpConstants.ACCESS_COOKIE_NAME, token)
            .httpOnly(true)
            .secure(cookieSecure)
            .sameSite("Lax")
            .path("/")
            .maxAge(Duration.ofDays(1))
            .build()

    private fun buildRefreshTokenCookie(sessionId: String, refreshToken: String): ResponseCookie =
        ResponseCookie.from(HttpConstants.REFRESH_COOKIE_NAME, "$sessionId.$refreshToken")
            .httpOnly(true)
            .secure(cookieSecure)
            .sameSite("Lax")
            .path("/")
            .maxAge(Duration.ofDays(7))
            .build()

    private fun expireCookie(name: String): ResponseCookie =
        ResponseCookie.from(name, "")
            .httpOnly(true)
            .secure(cookieSecure)
            .sameSite("Lax")
            .path("/")
            .maxAge(Duration.ZERO)
            .build()
}

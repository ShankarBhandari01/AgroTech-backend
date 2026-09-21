package com.farmerxential.agri.modules.auth.controller.impl

import com.farmerxential.agri.core.http.ClientIpResolver
import com.farmerxential.agri.core.observability.AuditRecorder
import org.springframework.http.HttpHeaders
import com.farmerxential.agri.contracts.tenant.TenantSignup
import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.modules.auth.controller.AuthApi
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.contracts.tenant.TenantSignupRequest
import com.farmerxential.agri.contracts.tenant.TenantSignupResponse
import com.farmerxential.agri.modules.auth.dto.response.CurrentUserResponse
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionInfo
import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionService
import com.farmerxential.agri.modules.auth.domain.usecase.LoginMeta
import com.farmerxential.agri.modules.auth.domain.usecase.GetCurrentUserUseCase
import com.farmerxential.agri.modules.auth.domain.usecase.InviteTokenService
import com.farmerxential.agri.modules.auth.domain.usecase.LoginUseCase
import com.farmerxential.agri.modules.auth.domain.usecase.RefreshTokenUseCase
import com.farmerxential.agri.shared.constants.HttpConstants
import jakarta.validation.Valid
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseCookie
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import java.time.Duration
import java.util.UUID
import org.slf4j.LoggerFactory

@RestController
class AuthController(
    private val deviceSessionService: DeviceSessionService,
    private val authUseCase: LoginUseCase,
    private val refreshTokenUseCase: RefreshTokenUseCase,
    private val tenantSignup: TenantSignup,
    private val inviteTokenService: InviteTokenService,
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val jwtTokenProvider: JwtTokenProvider,
    private val auditLogService: AuditLogService,
    private val auditRecorder: AuditRecorder,
    @Value("\${app.security.cookie-secure:true}") private val cookieSecure: Boolean
) : AuthApi {

    private val logger = LoggerFactory.getLogger(AuthController::class.java)

    /**
     * The caller's user id. Spring Security 7 types the `sub` claim as nullable, correctly — the JWT
     * spec does not require it. Every token this service mints carries one, so a token without a
     * subject is not one of ours and cannot identify a caller: 401, not a null threaded onward into
     * a lookup that would fail further from the cause.
     */
    private val Jwt.userId: String
        get() = subject ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token carries no subject")

    override suspend fun getMe(@AuthenticationPrincipal jwt: Jwt): ApiResponse<CurrentUserResponse> {
        val user = try {
            getCurrentUserUseCase.execute(jwt.userId)
        } catch (e: IllegalArgumentException) {
            throw ResponseStatusException(HttpStatus.UNAUTHORIZED, e.message)
        }

        return ApiResponse(
            success = true,
            message = "Current user fetched successfully",
            data = user
        )
    }

    override suspend fun login(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: LoginRequest,
        exchange: ServerWebExchange
    ): ApiResponse<LoginResponse> {
        // Both left null when unknown. The old "Unknown Device" / "Unknown IP" placeholders were
        // stored verbatim in columns that mean the caller's user agent and the caller's address —
        // a sign-in record asserting something specific and untrue. See ClientIpResolver: the
        // address was never a missing header, it was the loopback socket the proxy connects from.
        val meta = LoginMeta(
            userAgent = exchange.request.headers.getFirst(HttpHeaders.USER_AGENT),
            ipAddress = ClientIpResolver.resolve(exchange.request)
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

    override suspend fun refresh(exchange: ServerWebExchange): ApiResponse<RefreshTokenResponse> {
        val refreshCookie = exchange.request.cookies.getFirst(HttpConstants.REFRESH_COOKIE_NAME)?.value
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token is missing")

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
        exchange.response.addCookie(buildRefreshTokenCookie(sessionId, result.refreshToken))

        return ApiResponse(
            success = true,
            message = "Token refreshed successfully",
            data = result
        )
    }

    override suspend fun tenantSignup(
        @Valid @RequestBody request: TenantSignupRequest
    ): ApiResponse<TenantSignupResponse> {
        val result = tenantSignup.signup(request)
        return ApiResponse(success = true, message = result.message, data = result)
    }

    override suspend fun activate(
        @Valid @RequestBody request: com.farmerxential.agri.modules.auth.dto.request.ActivateAccountRequest
    ): ApiResponse<com.farmerxential.agri.modules.auth.dto.request.ActivateAccountResponse> {
        val userId = inviteTokenService.redeem(request.token, request.password)
            // One message for unknown, expired and already-used. Telling them apart would turn a
            // public endpoint into an oracle for which tokens exist and which have been spent.
            ?: throw IllegalArgumentException("This link is no longer valid. Ask an administrator to send a new one.")

        // Any session opened before the password was set must not survive it — the same reasoning
        // as the admin reset path, which revokes on the way out.
        deviceSessionService.revokeAllSessionsForUser(userId.toString())

        return ApiResponse(
            success = true,
            message = "Your account is ready. You can now sign in.",
            data = com.farmerxential.agri.modules.auth.dto.request.ActivateAccountResponse(
                activated = true,
                message = "Your account is ready. You can now sign in."
            )
        )
    }

    override suspend fun logout(exchange: ServerWebExchange): ApiResponse<Nothing> {
        val refreshCookie = exchange.request.cookies.getFirst(HttpConstants.REFRESH_COOKIE_NAME)?.value
        val sessionId = refreshCookie?.split(".", limit = 2)?.getOrNull(0)
        if (sessionId != null) {
            // Resolve the owner BEFORE revoking — revokeSession deletes the blob this reads.
            val owner = runCatching { deviceSessionService.getSessionOwner(sessionId) }.getOrNull()
            deviceSessionService.revokeSession(sessionId)
            owner?.let { (userId, tenantId) -> recordLogout(tenantId, userId, exchange) }
        }

        exchange.response.addCookie(expireCookie(HttpConstants.ACCESS_COOKIE_NAME))
        exchange.response.addCookie(expireCookie(HttpConstants.REFRESH_COOKIE_NAME))

        return ApiResponse(
            success = true,
            message = "Logged out successfully"
        )
    }

    // Logout is audited here, not by AuditLogWebFilter (which skips auth/logout): the filter reads
    // the access token off the request, and logout is routinely called once that token has already
    // expired — leaving user_id NULL on every logout row. The session id from the refresh cookie
    // identifies the user regardless of access-token state. Best-effort: never fail a logout.
    private suspend fun recordLogout(tenantId: String, userId: String, exchange: ServerWebExchange) {
        try {
            auditRecorder.recordAuthEvent(
                tenantId = tenantId,
                userId = UUID.fromString(userId),
                actionType = "LOGOUT",
                resource = "auth/logout",
                status = "SUCCESS",
                ipAddress = ClientIpResolver.resolve(exchange.request),
                userAgent = exchange.request.headers.getFirst(HttpHeaders.USER_AGENT),
            )
        } catch (e: Exception) {
            logger.warn("Failed to record logout for user $userId: ${e.message}")
        }
    }

    override suspend fun getSessions(@AuthenticationPrincipal jwt: Jwt): ApiResponse<List<DeviceSessionInfo>> {
        val currentSessionId = jwt.getClaimAsString("sessionId")
        val sessions = deviceSessionService.getUserSessions(jwt.userId, currentSessionId)
        return ApiResponse(
            success = true,
            message = "Active sessions retrieved successfully.",
            data = sessions
        )
    }

    override suspend fun revokeOneSession(
        @AuthenticationPrincipal jwt: Jwt,
        @PathVariable id: String
    ): ApiResponse<Boolean> {
        val revoked = deviceSessionService.revokeSessionForUser(jwt.userId, id)
        return ApiResponse(
            success = true,
            message = if (revoked) "Session revoked successfully." else "Session not found or could not be revoked.",
            data = revoked
        )
    }

    override suspend fun revokeAllOtherSessions(@AuthenticationPrincipal jwt: Jwt): ApiResponse<Nothing> {
        // Required, not defaulted. "Revoke every session but this one" has no meaning if the caller
        // cannot say which one is theirs, and the empty-string fallback used elsewhere would match
        // no session id — revoking all of them, including the caller's, with a success message.
        val currentSessionId = jwt.getClaimAsString("sessionId")
            ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token carries no session id")
        deviceSessionService.revokeAllOtherSessions(jwt.userId, currentSessionId)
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

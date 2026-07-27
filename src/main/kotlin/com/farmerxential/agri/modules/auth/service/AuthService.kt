package com.farmerxential.agri.modules.auth.service

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import kotlinx.coroutines.flow.toList
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Service
import java.util.Locale.getDefault
import java.util.UUID

/** userAgent/ipAddress extracted at the controller from the request — mirrors Nest's login.usecase.ts meta param. */
data class LoginMeta(val userAgent: String = "Unknown Device", val ipAddress: String = "Unknown IP")

interface AuthService {
    suspend fun login(request: LoginRequest, tenantIdHeader: String, meta: LoginMeta = LoginMeta()): LoginResponse

    // Renamed from (userId, ...) — refresh is now session-scoped, not user-scoped, matching
    // Nest's real per-device session model (see DeviceSessionService). The refresh cookie now
    // carries a sessionId prefix instead of a userId one.
    suspend fun refreshToken(sessionId: String, presentedRefreshToken: String): RefreshTokenResponse
}

@Service
class AuthServiceImpl(
    private val userRepository: UserRepositoryPort,
    private val roleRepository: RoleRepositoryPort,
    private val jwtTokenProvider: JwtTokenProvider,
    private val sessionService: SessionService,
    private val deviceSessionService: DeviceSessionService,
    private val tenantResolver: TenantResolver
) : AuthService {
    private val passwordEncoder = BCryptPasswordEncoder()

    override suspend fun login(request: LoginRequest, tenantIdHeader: String, meta: LoginMeta): LoginResponse {
        val tenantUuid = tenantResolver.resolve(tenantIdHeader.lowercase(getDefault()))
            ?: throw IllegalArgumentException("Invalid credentials")

        // authenticate_user() returns the role names alongside the user row in one round trip,
        // so there's no separate roles query needed here (unlike refreshToken/getCurrentUser,
        // which only have a bare user id to start from).
        val user = userRepository.authenticateUser(tenantUuid, request.email)
            ?: throw IllegalArgumentException("Invalid credentials")

        if (!passwordEncoder.matches(request.password, user.passwordHash)) {
            throw IllegalArgumentException("Invalid credentials")
        }

        val roles = resolveRoles(user.roles)
        val sessionId = UUID.randomUUID().toString()

        val token = issueAccessToken(
            userId = user.userId.toString(),
            tenantId = user.tenantId.toString(),
            email = user.email,
            roles = roles,
            sessionId = sessionId
        )

        // New, session-scoped, genuinely multi-device tracking — backs the self-service
        // GET/DELETE /auth/sessions endpoints (see DeviceSessionService for the full design).
        deviceSessionService.createSession(
            sessionId = sessionId,
            userId = user.userId.toString(),
            tenantId = user.tenantId.toString(),
            userAgent = meta.userAgent,
            ipAddress = meta.ipAddress
        )
        val refreshToken = deviceSessionService.issueRefreshToken(sessionId)

        // Old, single-slot-per-user tracking kept alongside for backward compat — this is what
        // the existing admin-wide session view (AdminSessionController) and the earlier
        // self-service /sessions/{userId} controller both still read from. Not removed: the goal
        // here is adding the new faithful multi-device feature, not breaking the old one. A known
        // duplication (two parallel session records written per login) worth a follow-up cleanup
        // pass once the old controller's fate is decided.
        sessionService.createSession(
            userId = user.userId.toString(),
            session = UserSessionInfo(
                userId = user.userId.toString(),
                tenantId = user.tenantId.toString(),
                email = user.email,
                roles = roles.map { it.name }
            )
        )

        return LoginResponse(token = token, refreshToken = refreshToken)
    }

    override suspend fun refreshToken(sessionId: String, presentedRefreshToken: String): RefreshTokenResponse {
        val rotatedToken = deviceSessionService.validateAndRotateRefreshToken(sessionId, presentedRefreshToken)
            ?: throw IllegalArgumentException("Refresh token is invalid, expired, or has been revoked")

        val userIdStr = deviceSessionService.getUserIdForSession(sessionId)
            ?: throw IllegalArgumentException("Refresh token is invalid, expired, or has been revoked")

        val userUuid = try {
            UUID.fromString(userIdStr)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Refresh token is invalid, expired, or has been revoked")
        }

        val user = userRepository.findById(userUuid)
            ?: throw IllegalArgumentException("Refresh token is invalid, expired, or has been revoked")

        val roles = resolveUserRoles(user.id!!)
        val token = issueAccessToken(
            userId = user.id.toString(),
            tenantId = user.tenantId.toString(),
            email = user.email ?: "",
            roles = roles,
            sessionId = sessionId
        )

        return RefreshTokenResponse(token = token, refreshToken = rotatedToken)
    }

    private suspend fun resolveUserRoles(userId: UUID): List<RoleEnum> {
        val roleNames = roleRepository.findRoleNamesByUserId(userId).toList()
        return resolveRoles(roleNames)
    }

    private fun resolveRoles(roleNames: List<String>): List<RoleEnum> {
        val roles = roleNames.mapNotNull { name ->
            try {
                RoleEnum.valueOf(name)
            } catch (e: IllegalArgumentException) {
                null
            }
        }
        return roles.ifEmpty { listOf(RoleEnum.FARMER) }
    }

    private fun issueAccessToken(userId: String, tenantId: String, email: String, roles: List<RoleEnum>, sessionId: String): String {
        return jwtTokenProvider.generateToken(
            userId = userId,
            tenantId = tenantId,
            email = email,
            roles = roles,
            sessionId = sessionId
        )
    }
}

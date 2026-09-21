package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import kotlinx.coroutines.flow.toList
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Service
import java.util.Locale.getDefault
import java.util.UUID
import com.farmerxential.agri.core.observability.AuditRecorder

@Service
class AuthServiceImpl(
    private val userRepository: UserRepositoryPort,
    private val roleRepository: RoleRepositoryPort,
    private val jwtTokenProvider: JwtTokenProvider,
    private val deviceSessionService: DeviceSessionService,
    private val tenantResolver: TenantResolver,
    private val tenantDirectory: com.farmerxential.agri.contracts.tenant.TenantDirectory,
    private val auditLogService: AuditLogService,
    private val auditRecorder: AuditRecorder
) : AuthService {
    private val passwordEncoder = BCryptPasswordEncoder()
    private val logger = LoggerFactory.getLogger(AuthServiceImpl::class.java)

    override suspend fun login(request: LoginRequest, tenantIdHeader: String, meta: LoginMeta): LoginResponse {
        val tenantUuid = tenantResolver.resolve(tenantIdHeader.lowercase(getDefault()))
            ?: throw IllegalArgumentException("Invalid credentials")

        // Everything below reads users, roles, sessions and settings, all of which are now
        // tenant-isolated in the database. The tenant is known from the header before any of that
        // happens, which is the only reason those tables could be covered at all.
        return TenantContext.withTenant(tenantUuid.toString()) { doLogin(request, tenantUuid, meta) }
    }

    private suspend fun doLogin(request: LoginRequest, tenantUuid: UUID, meta: LoginMeta): LoginResponse {

        // Sign-ins are recorded HERE, not by AuditLogWebFilter (which skips auth/login for exactly
        // this reason): the filter reads the JWT off the REQUEST, and a login request has no token
        // yet — the token is minted in the response. Every login row it wrote therefore had
        // user_id = NULL and never appeared in a user's sign-in history.
        // The tenant gate. Without it PENDING is decoration: a self-registered organisation could
        // sign in immediately and approval would decide nothing. Checked BEFORE the credential so a
        // suspended or unapproved tenant cannot be used to probe which emails exist.
        val tenant = tenantDirectory.findTenant(tenantUuid)
        if (tenant == null || !tenant.status.allowsLogin) {
            recordLoginAttempt(tenantUuid.toString(), null, "FAILED", meta)
            throw IllegalArgumentException(
                when (tenant?.status) {
                    TenantStatus.PENDING ->
                        "This organisation is awaiting approval. You will be able to sign in once it is approved."
                    TenantStatus.REJECTED -> "This organisation's registration was not approved."
                    TenantStatus.SUSPENDED -> "This organisation's access has been suspended."
                    else -> "Invalid credentials"
                }
            )
        }

        val user = userRepository.authenticateUser(tenantUuid, request.email.lowercase(getDefault()))
        if (user == null) {
            // Unknown email: no user to attribute, but the attempt is still worth keeping — a burst
            // of these from one IP is the signal you want.
            recordLoginAttempt(tenantUuid.toString(), null, "FAILED", meta)
            throw IllegalArgumentException("Invalid credentials")
        }

        if (!passwordEncoder.matches(request.password, user.passwordHash)) {
            recordLoginAttempt(tenantUuid.toString(), user.userId, "FAILED", meta)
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
        deviceSessionService.createSession(
            sessionId = sessionId,
            userId = user.userId.toString(),
            tenantId = user.tenantId.toString(),
            userAgent = meta.userAgent,
            ipAddress = meta.ipAddress
        )
        val refreshToken = deviceSessionService.issueRefreshToken(sessionId)

        recordLoginAttempt(user.tenantId.toString(), user.userId, "SUCCESS", meta)

        return LoginResponse(token = token, refreshToken = refreshToken)
    }

    /**
     * Best-effort: an audit write must never turn a successful login into a 500, nor mask the
     * "Invalid credentials" error on a failed one. Mirrors how AuditLogWebFilter swallows its own
     * failures.
     */
    private suspend fun recordLoginAttempt(tenantId: String, userId: UUID?, status: String, meta: LoginMeta) {
        try {
            // Through AuditRecorder rather than straight to the log service: sign-in rows were the
            // only ones with no device and no location, on the one screen — "Recent Activity &
            // Sign-in History" — where those are the whole question. The user agent was already
            // sitting in `meta` and simply was not being passed on.
            auditRecorder.recordAuthEvent(
                tenantId = tenantId,
                userId = userId,
                actionType = "LOGIN",
                resource = "auth/login",
                status = status,
                ipAddress = meta.ipAddress,
                userAgent = meta.userAgent,
            )
        } catch (e: Exception) {
            logger.warn("Failed to record $status login for user $userId: ${e.message}")
        }
    }

    /** Best-effort, like every other audit side-effect: a failed write must never fail the refresh. */
    private suspend fun recordRefresh(tenantId: String, userIdStr: String) {
        try {
            auditRecorder.recordAuthEvent(
                tenantId = tenantId,
                userId = UUID.fromString(userIdStr),
                actionType = "REFRESH",
                resource = "auth/refresh",
                status = "SUCCESS",
                ipAddress = null,
                userAgent = null,
            )
        } catch (e: Exception) {
            logger.warn("Failed to record refresh for user $userIdStr: ${e.message}")
        }
    }

    override suspend fun refreshToken(sessionId: String, presentedRefreshToken: String): RefreshTokenResponse {
        val rotatedToken = deviceSessionService.validateAndRotateRefreshToken(sessionId, presentedRefreshToken)
            ?: throw IllegalArgumentException("Refresh token is invalid, expired, or has been revoked")

        // getSessionOwner, not getUserIdForSession: the session blob carries the tenant too, and it
        // has to be known before `users` is read now that the table is isolated. Redis, not the
        // database, so there is no ordering problem.
        val (userIdStr, sessionTenantId) = deviceSessionService.getSessionOwner(sessionId)
            ?: throw IllegalArgumentException("Refresh token is invalid, expired, or has been revoked")

        return TenantContext.withTenant(sessionTenantId) {
            completeRefresh(sessionId, rotatedToken, userIdStr, sessionTenantId)
        }
    }

    private suspend fun completeRefresh(
        sessionId: String,
        rotatedToken: String,
        userIdStr: String,
        tenantId: String,
    ): RefreshTokenResponse {
        // Audited here rather than by AuditLogWebFilter: a refresh runs precisely when the access
        // token has expired, so the filter has no valid token to attribute it to and used to fall
        // back to the caller-supplied X-Tenant header. Here both the tenant and the user come from
        // the session blob, which only this server can have written.
        recordRefresh(tenantId, userIdStr)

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

    private suspend fun issueAccessToken(userId: String, tenantId: String, email: String, roles: List<RoleEnum>, sessionId: String): String {
        return jwtTokenProvider.generateToken(
            userId = userId,
            tenantId = tenantId,
            email = email,
            roles = roles,
            sessionId = sessionId,
            // Bounded by the tenant's inactivity window. The token is stateless, so without this it
            // would keep working on its own for the full configured lifetime — the session record
            // could expire and the user would carry on regardless, which is precisely the thing
            // "log out inactive users after N minutes" is supposed to prevent.
            ttlMillis = deviceSessionService.sessionTimeoutMillis(tenantId)
        )
    }
}

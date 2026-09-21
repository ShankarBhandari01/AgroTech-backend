package com.farmerxential.agri.auth

import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.AuthUserProjection
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.domain.usecase.AuthService
import com.farmerxential.agri.modules.auth.domain.usecase.AuthServiceImpl
import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionService
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.util.UUID
import com.farmerxential.agri.modules.auth.domain.usecase.LoginMeta

class AuthServiceTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var roleRepository: RoleRepositoryPort
    private lateinit var jwtTokenProvider: JwtTokenProvider
    private lateinit var deviceSessionService: DeviceSessionService
    private lateinit var tenantResolver: TenantResolver
    private lateinit var tenantDirectory: com.farmerxential.agri.contracts.tenant.TenantDirectory
    private lateinit var auditLogService: com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
    private lateinit var authService: AuthService
    private lateinit var auditRecorder: com.farmerxential.agri.core.observability.AuditRecorder
    private val passwordEncoder = BCryptPasswordEncoder()

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        roleRepository = mockk()
        jwtTokenProvider = mockk()
        deviceSessionService = mockk()
        tenantResolver = mockk()
        auditLogService = mockk()
        coEvery { auditLogService.recordLog(any(), any()) } returns mockk()
        tenantDirectory = mockk()
        // Default: an ACTIVE tenant, so existing tests exercise the credential path rather than
        // tripping the new tenant gate.
        coEvery { tenantDirectory.findTenant(any()) } returns
            com.farmerxential.agri.contracts.tenant.TenantBrief(
                id = UUID.randomUUID(), code = "TTTTTT",
                status = com.farmerxential.agri.contracts.tenant.TenantStatus.ACTIVE,
            )
        auditRecorder = mockk(relaxed = true)
        authService = AuthServiceImpl(
            userRepository, roleRepository, jwtTokenProvider, deviceSessionService, tenantResolver,
            tenantDirectory, auditLogService, auditRecorder
        )

        coEvery { roleRepository.findRoleNamesByUserId(any()) } returns emptyFlow()
        coEvery { deviceSessionService.createSession(any(), any(), any(), any(), any()) } returns Unit
        coEvery { deviceSessionService.issueRefreshToken(any()) } returns "mock-refresh-token"
        // The access token is now bounded by the tenant's inactivity window, so issuing one asks
        // for it. 24h keeps these tests on the previous behaviour.
        coEvery { deviceSessionService.sessionTimeoutMillis(any()) } returns 86_400_000L
    }

    @Test
    fun `login returns a minimal LoginResponse using roles from authenticate_user`() = runTest {
        // Arrange
        val email = "farmer@adamawa.ng"
        val rawPassword = "securePassword123"
        val userId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()

        val authUser = AuthUserProjection(
            userId = userId,
            tenantId = tenantId,
            email = email,
            passwordHash = passwordEncoder.encode(rawPassword)!!,
            roles = listOf("FARMER")
        )

        coEvery { tenantResolver.resolve(tenantId.toString()) } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns authUser
        coEvery { jwtTokenProvider.generateToken(any(), any(), any(), any(), any(), any()) } returns "mock-jwt-token-string"

        // Act
        val response = authService.login(LoginRequest(email, rawPassword), tenantId.toString())

        // Assert
        assertNotNull(response)
        assertEquals("mock-jwt-token-string", response.token)
        assertEquals("mock-refresh-token", response.refreshToken)
        coVerify(exactly = 0) { roleRepository.findRoleNamesByUserId(any()) }
        coVerify(exactly = 1) { deviceSessionService.createSession(any(), userId.toString(), tenantId.toString(), any(), any()) }
    }

    // The bug this pins: AuditLogWebFilter reads the JWT off the request, and a login request has
    // none yet, so every auth/login row it wrote had user_id = NULL and the admin panel's sign-in
    // history was permanently empty. Attribution has to happen here, where the user is known.
    @Test
    fun `login records an attributed LOGIN audit entry`() = runTest {
        val email = "farmer@adamawa.ng"
        val rawPassword = "securePassword123"
        val userId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()
        val authUser = AuthUserProjection(
            userId = userId,
            tenantId = tenantId,
            email = email,
            passwordHash = passwordEncoder.encode(rawPassword)!!,
            roles = listOf("FARMER")
        )
        coEvery { tenantResolver.resolve(tenantId.toString()) } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns authUser
        coEvery { jwtTokenProvider.generateToken(any(), any(), any(), any(), any(), any()) } returns "mock-jwt-token-string"
        val loggedUserId = slot<UUID>()
        val loggedAction = slot<String>()
        val loggedStatus = slot<String>()
        val loggedUserAgent = slot<String>()
        coEvery {
            auditRecorder.recordAuthEvent(any(), capture(loggedUserId), capture(loggedAction), any(), capture(loggedStatus), any(), capture(loggedUserAgent))
        } returns Unit

        authService.login(
            LoginRequest(email, rawPassword),
            tenantId.toString(),
            LoginMeta(userAgent = "Mozilla/5.0 (Linux; Android 14) Chrome/120", ipAddress = "41.58.120.9"),
        )

        assertEquals(userId, loggedUserId.captured, "login must be attributed to the user")
        assertEquals("LOGIN", loggedAction.captured)
        assertEquals("SUCCESS", loggedStatus.captured)
        // The point of routing this through AuditRecorder: sign-in rows were the only ones with no
        // device and no location, on the one screen where those are the question being asked. The
        // user agent was already in LoginMeta and was simply not being passed on.
        assertEquals("Mozilla/5.0 (Linux; Android 14) Chrome/120", loggedUserAgent.captured)
    }

    @Test
    fun `login records a FAILED audit entry attributed to the user on a wrong password`() = runTest {
        val email = "farmer@adamawa.ng"
        val userId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()
        val authUser = AuthUserProjection(
            userId = userId,
            tenantId = tenantId,
            email = email,
            passwordHash = passwordEncoder.encode("correctPassword")!!,
            roles = listOf("FARMER")
        )
        coEvery { tenantResolver.resolve(tenantId.toString()) } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns authUser
        val loggedUserId = slot<UUID>()
        val loggedStatus = slot<String>()
        coEvery {
            auditRecorder.recordAuthEvent(any(), capture(loggedUserId), any(), any(), capture(loggedStatus), any(), any())
        } returns Unit

        assertThrows<IllegalArgumentException> {
            authService.login(LoginRequest(email, "wrongPassword"), tenantId.toString())
        }

        assertEquals(userId, loggedUserId.captured)
        assertEquals("FAILED", loggedStatus.captured)
    }

    @Test
    fun `login throws IllegalArgumentException when password fails`() = runTest {
        // Arrange
        val email = "farmer@adamawa.ng"
        val tenantId = UUID.randomUUID()
        val authUser = AuthUserProjection(
            userId = UUID.randomUUID(),
            tenantId = tenantId,
            email = email,
            passwordHash = passwordEncoder.encode("correctPassword")!!,
            roles = listOf("FARMER")
        )

        coEvery { tenantResolver.resolve("tenant-1") } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns authUser

        // Act & Assert
        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                authService.login(LoginRequest(email, "wrongPassword"), "tenant-1")
            }
        }
    }

    @Test
    fun `login throws IllegalArgumentException when tenant cannot be resolved`() = runTest {
        val email = "farmer@adamawa.ng"
        coEvery { tenantResolver.resolve("unknown-tenant") } returns null

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                authService.login(LoginRequest(email, "irrelevant"), "unknown-tenant")
            }
        }
    }

    @Test
    fun `login throws IllegalArgumentException when no user matches the email`() = runTest {
        val email = "nobody@adamawa.ng"
        val tenantId = UUID.randomUUID()
        coEvery { tenantResolver.resolve(tenantId.toString()) } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns null

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                authService.login(LoginRequest(email, "irrelevant"), tenantId.toString())
            }
        }
    }

    @Test
    fun `refreshToken rotates the refresh token and issues a new access token`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()
        val sessionId = UUID.randomUUID().toString()
        val mockUser = User(
            id = userId,
            tenantId = tenantId,
            firstName = "Musa",
            lastName = "Adam",
            email = "musa@adamawa.ng",
            phone = "+2348012345678",
            passwordHash = "hashed"
        )

        coEvery { deviceSessionService.validateAndRotateRefreshToken(sessionId, "old-token") } returns "rotated-token"
        coEvery { deviceSessionService.getSessionOwner(sessionId) } returns (userId.toString() to UUID.randomUUID().toString())
        coEvery { userRepository.findById(userId) } returns mockUser
        coEvery { jwtTokenProvider.generateToken(any(), any(), any(), any(), any(), any()) } returns "new-jwt-token"

        // Act
        val result = authService.refreshToken(sessionId, "old-token")

        // Assert
        assertEquals("new-jwt-token", result.token)
        assertEquals("rotated-token", result.refreshToken)
    }

    @Test
    fun `refreshToken throws when the presented token is invalid`() = runTest {
        val sessionId = UUID.randomUUID().toString()
        coEvery { deviceSessionService.validateAndRotateRefreshToken(sessionId, "bad-token") } returns null

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                authService.refreshToken(sessionId, "bad-token")
            }
        }
    }

    @Test
    fun `refreshToken throws when the session's user cannot be resolved`() = runTest {
        val sessionId = UUID.randomUUID().toString()
        coEvery { deviceSessionService.validateAndRotateRefreshToken(sessionId, "old-token") } returns "rotated-token"
        coEvery { deviceSessionService.getSessionOwner(sessionId) } returns null

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                authService.refreshToken(sessionId, "old-token")
            }
        }
    }
}

package com.farmerxential.agri.auth

import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.AuthUserProjection
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.service.AuthService
import com.farmerxential.agri.modules.auth.service.AuthServiceImpl
import com.farmerxential.agri.modules.auth.service.DeviceSessionService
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

class AuthServiceTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var roleRepository: RoleRepositoryPort
    private lateinit var jwtTokenProvider: JwtTokenProvider
    private lateinit var deviceSessionService: DeviceSessionService
    private lateinit var tenantResolver: TenantResolver
    private lateinit var tenantRepository: com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
    private lateinit var auditLogService: com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
    private lateinit var authService: AuthService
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
        tenantRepository = mockk()
        // Default: an ACTIVE tenant, so existing tests exercise the credential path rather than
        // tripping the new tenant gate.
        coEvery { tenantRepository.findById(any()) } returns
            com.farmerxential.agri.modules.tenant.domain.model.Tenant(
                id = UUID.randomUUID(), name = "t", slug = "t", code = "TTTTTT",
                status = com.farmerxential.agri.core.enums.TenantStatus.ACTIVE,
                type = com.farmerxential.agri.core.enums.TenantType.COMPANY
            )
        authService = AuthServiceImpl(
            userRepository, roleRepository, jwtTokenProvider, deviceSessionService, tenantResolver,
            tenantRepository, auditLogService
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
            passwordHash = passwordEncoder.encode(rawPassword),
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
            passwordHash = passwordEncoder.encode(rawPassword),
            roles = listOf("FARMER")
        )
        coEvery { tenantResolver.resolve(tenantId.toString()) } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns authUser
        coEvery { jwtTokenProvider.generateToken(any(), any(), any(), any(), any(), any()) } returns "mock-jwt-token-string"
        val logged = slot<com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest>()
        coEvery { auditLogService.recordLog(any(), capture(logged)) } returns mockk()

        authService.login(LoginRequest(email, rawPassword), tenantId.toString())

        assertEquals(userId, logged.captured.userId, "login must be attributed to the user")
        assertEquals("LOGIN", logged.captured.action)
        assertEquals("SUCCESS", logged.captured.status)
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
            passwordHash = passwordEncoder.encode("correctPassword"),
            roles = listOf("FARMER")
        )
        coEvery { tenantResolver.resolve(tenantId.toString()) } returns tenantId
        coEvery { userRepository.authenticateUser(tenantId, email) } returns authUser
        val logged = slot<com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest>()
        coEvery { auditLogService.recordLog(any(), capture(logged)) } returns mockk()

        assertThrows<IllegalArgumentException> {
            authService.login(LoginRequest(email, "wrongPassword"), tenantId.toString())
        }

        assertEquals(userId, logged.captured.userId)
        assertEquals("FAILED", logged.captured.status)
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
            passwordHash = passwordEncoder.encode("correctPassword"),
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
        coEvery { deviceSessionService.getUserIdForSession(sessionId) } returns userId.toString()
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
        coEvery { deviceSessionService.getUserIdForSession(sessionId) } returns null

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                authService.refreshToken(sessionId, "old-token")
            }
        }
    }
}

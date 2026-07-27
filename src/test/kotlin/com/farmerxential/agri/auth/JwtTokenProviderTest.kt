package com.farmerxential.agri.auth

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.security.JwtTokenProvider
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment

class JwtTokenProviderTest {

    private lateinit var jwtTokenProvider: JwtTokenProvider
    private val secret = "super-secret-jwt-key-for-farmerxential-platform-2026-high-security"

    @BeforeEach
    fun setUp() {
        // No active profiles set (mirrors a bare local run) — JwtTokenProvider's own init check
        // only rejects this literal default secret outside the dev profile.
        jwtTokenProvider = JwtTokenProvider(secret, 86400000L, "farmerxential-agri-api", "farmerxential-agri-clients", MockEnvironment())
    }

    @Test
    fun `generateToken creates valid JWT token with tenant and subject claims`() {
        // Arrange
        val userId = "user-123-uuid"
        val tenantId = "tenant-adamawa-456"
        val email = "extension@adamawa.gov.ng"
        val roles = listOf(RoleEnum.EXTENSION_WORKER, RoleEnum.ADMIN)
        val sessionId = "session-abc-789"

        // Act
        val token = jwtTokenProvider.generateToken(userId, tenantId, email, roles, sessionId)

        // Assert
        assertNotNull(token)
        assertTrue(jwtTokenProvider.validateToken(token))
        assertEquals(userId, jwtTokenProvider.getUserIdFromToken(token))
        assertEquals(tenantId, jwtTokenProvider.getTenantIdFromToken(token))
        assertEquals(sessionId, jwtTokenProvider.getSessionIdFromToken(token))
    }

    @Test
    fun `validateToken returns false for invalid token`() {
        assertFalse(jwtTokenProvider.validateToken("invalid.jwt.token"))
    }

    @Test
    fun `constructor rejects the shipped default secret outside the dev profile`() {
        val prodEnvironment = MockEnvironment().apply { setActiveProfiles("prod") }
        assertThrows(IllegalArgumentException::class.java) {
            JwtTokenProvider(secret, 86400000L, "farmerxential-agri-api", "farmerxential-agri-clients", prodEnvironment)
        }
    }

    @Test
    fun `constructor allows the shipped default secret in the dev profile`() {
        val devEnvironment = MockEnvironment().apply { setActiveProfiles("dev") }
        assertDoesNotThrow {
            JwtTokenProvider(secret, 86400000L, "farmerxential-agri-api", "farmerxential-agri-clients", devEnvironment)
        }
    }
}

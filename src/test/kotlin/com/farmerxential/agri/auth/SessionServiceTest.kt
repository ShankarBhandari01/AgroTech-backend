package com.farmerxential.agri.auth

import com.farmerxential.agri.modules.auth.service.SessionService
import com.farmerxential.agri.modules.auth.service.SessionServiceImpl
import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.redisson.api.RBucket
import org.redisson.api.RedissonClient
import org.redisson.client.codec.Codec

class SessionServiceTest {

    private lateinit var redissonClient: RedissonClient
    private lateinit var bucket: RBucket<UserSessionInfo>
    private lateinit var sessionService: SessionService

    @BeforeEach
    fun setUp() {
        redissonClient = mockk()
        bucket = mockk(relaxed = true)
        sessionService = SessionServiceImpl(redissonClient, ObjectMapper())
    }

    @Test
    fun `getSession retrieves session from Redis bucket`() = runTest {
        // Arrange
        val userId = "user-777"
        val mockSession = UserSessionInfo(userId = userId, tenantId = "tenant-1", email = "test@adamawa.ng")

        every { redissonClient.getBucket<UserSessionInfo>("session:$userId", any<Codec>()) } returns bucket
        every { bucket.get() } returns mockSession

        // Act
        val result = sessionService.getSession(userId)

        // Assert
        assertNotNull(result)
        assertEquals(userId, result?.userId)
    }
}

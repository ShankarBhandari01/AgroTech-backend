package com.farmerxential.agri.infra

import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.ml.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.PythonMlResponse
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient

class FastApiMlClientTest {

    private lateinit var webClientBuilder: WebClient.Builder
    private lateinit var client: FastApiMlClient

    @BeforeEach
    fun setUp() {
        webClientBuilder = mockk(relaxed = true)
        client = FastApiMlClient(webClientBuilder, TimeLimiterRegistry.ofDefaults(), "http://localhost:8000")
    }

    @Test
    fun `predictFallback returns fallback response when service throws exception`() = runTest {
        // Arrange
        val payload = PythonFarmerPayload(farmer_id = "farmer-uuid-123")
        val ex = RuntimeException("Connection refused")

        // Act
        val fallback = client.predictFallback(payload, ex)

        // Assert
        assertNotNull(fallback)
        assertEquals("FALLBACK", fallback.status)
        assertEquals(45.0, fallback.risk_score_percent)
    }
}

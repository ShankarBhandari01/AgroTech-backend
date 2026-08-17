package com.farmerxential.agri.infra

import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.impl.FastApiMlClientImpl
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient

class FastApiMlClientTest {

    private lateinit var webClientBuilder: WebClient.Builder
    private lateinit var client: FastApiMlClientImpl

    @BeforeEach
    fun setUp() {
        webClientBuilder = mockk(relaxed = true)
        client = FastApiMlClientImpl(webClientBuilder, TimeLimiterRegistry.ofDefaults(), "http://localhost:8000")
    }

    @Test
    fun `predictFallback marks the result degraded and fabricates no assessment`() = runTest {
        val payload = PythonFarmerPayload(farmer_id = "farmer-uuid-123")
        val ex = RuntimeException("Connection refused")

        val fallback = client.predictFallback(payload, ex)

        assertNotNull(fallback)
        assertEquals("FALLBACK", fallback.status)
        assertEquals("farmer-uuid-123", fallback.field_id)
        // The old fallback returned 45.0 and an invented disease name, which downstream persisted
        // into farmer_profiles.vulnerability_score as though it were a real assessment. An outage
        // must be distinguishable from a low-risk farm.
        assertNull(fallback.risk_score_percent)
        assertNull(fallback.inference)
        assertNull(fallback.risk_assessment)
        assertNull(fallback.confidence)
    }

    @Test
    fun `coldstart fallback carries the coordinates and no score`() = runTest {
        val payload = PythonColdstartPayload(latitude = 10.85, longitude = 7.66)

        val fallback = client.predictColdstartFallback(payload, RuntimeException("timeout"))

        assertEquals("FALLBACK", fallback.status)
        assertEquals("coldstart-10.85-7.66", fallback.field_id)
        assertNull(fallback.risk_score_percent)
    }

    @Test
    fun `cropHealth fallback reports unavailable rather than an invented index`() = runTest {
        val fallback = client.cropHealthFallback(10.85, 7.66, RuntimeException("circuit open"))

        assertFalse(fallback.available)
        assertNull(fallback.crop_health)
        assertNotNull(fallback.reason)
    }
}

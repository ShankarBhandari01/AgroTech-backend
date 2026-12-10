package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.DefaultObservationPolicy
import com.farmerxential.agri.core.observability.AuditLogWebFilter
import com.farmerxential.agri.core.observability.ViewLogDeduper
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.contracts.observability.ActivityRecorder
import com.farmerxential.agri.contracts.observability.GeoLocation
import com.farmerxential.agri.contracts.observability.GeoLocator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import java.util.UUID

class AuditLogWebFilterTest {

    private lateinit var activityRecorder: ActivityRecorder
    private lateinit var jwtTokenProvider: JwtTokenProvider
    private lateinit var viewLogDeduper: ViewLogDeduper
    private lateinit var filter: AuditLogWebFilter
    private lateinit var chain: WebFilterChain

    @BeforeEach
    fun setUp() {
        activityRecorder = mockk()
        jwtTokenProvider = mockk()
        // Always admits: these tests are about the filter's own rules, not the dedupe window.
        viewLogDeduper = mockk()
        coEvery { viewLogDeduper.shouldRecord(any(), any(), any()) } returns true
        filter = AuditLogWebFilter(activityRecorder, jwtTokenProvider, viewLogDeduper, DefaultObservationPolicy(), object : GeoLocator { override suspend fun locate(ipAddress: String?) = GeoLocation.UNKNOWN })
        chain = mockk()
        every { chain.filter(any()) } returns Mono.empty()
        coEvery { activityRecorder.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns Unit
    }

    @Test
    fun `records an entry for a mutating request with a valid JWT`() = runTest {
        val userId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()
        val exchange = MockServerWebExchange.from(
            MockServerHttpRequest.post("/api/v1/farmers/${userId}/verify")
                .header("Authorization", "Bearer valid-token")
        )
        exchange.response.statusCode = HttpStatus.OK

        every { jwtTokenProvider.validateToken("valid-token") } returns true
        every { jwtTokenProvider.getTenantIdFromToken("valid-token") } returns tenantId.toString()
        every { jwtTokenProvider.getUserIdFromToken("valid-token") } returns userId.toString()

        filter.filter(exchange, chain).block()

        coVerify(timeout = 2000) {
            activityRecorder.record(
                tenantId = tenantId.toString(),
                userId = userId,
                action = "POST",
                resource = "farmers/$userId/verify",
                resourceId = any(),
                status = "SUCCESS",
                ipAddress = any(),
                userAgent = any(),
                actionType = any(),
                entityType = any(),
                entityLabel = any(),
                changes = any(),
                deviceType = any(),
                osName = any(),
                browserName = any(),
            )
        }
    }

    @Test
    fun `does not audit GET requests`() = runTest {
        val exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/farmers"))
        exchange.response.statusCode = HttpStatus.OK

        filter.filter(exchange, chain).block()

        coVerify(exactly = 0) { activityRecorder.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `does not audit a request whose only tenant claim is the X-Tenant header`() = runTest {
        // The header is caller-supplied and unverified without a token. Honouring it let anyone
        // write rows into another organisation's audit trail.
        val exchange = MockServerWebExchange.from(
            MockServerHttpRequest.delete("/api/v1/roles/${UUID.randomUUID()}").header("X-Tenant", "farmerxential-org")
        )
        exchange.response.statusCode = HttpStatus.BAD_REQUEST

        filter.filter(exchange, chain).block()

        coVerify(exactly = 0) { activityRecorder.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }
}

package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.DefaultObservationPolicy
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.core.observability.AuditLogWebFilter
import com.farmerxential.agri.core.observability.ViewLogDeduper
import com.farmerxential.agri.contracts.observability.ActivityRecorder
import com.farmerxential.agri.contracts.observability.GeoLocation
import com.farmerxential.agri.contracts.observability.GeoLocator
import io.mockk.coVerify
import io.mockk.every
import io.mockk.coEvery
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import java.util.UUID

/**
 * One action must produce one row.
 *
 * Two layers write audit entries: the filter, which guarantees a row exists for every mutating
 * request, and the services, which additionally know the record's name and what changed. Without
 * the marker reconciling them, approving a farmer writes two rows — a good one from the service and
 * a poorer duplicate reading "PATCH farmers/<uuid>".
 *
 * ## Why this test is shaped the way it is
 *
 * The first version asserted only that no row was written when the marker was present — and it
 * passed even with the marker check deleted from the filter, because a request with no valid token
 * never reaches the write anyway. It was vacuous in exactly the way the plan warned about.
 *
 * So the token is stubbed valid here, and BOTH directions are asserted: without the marker the
 * filter records, with it the filter does not. The pair is what makes the second assertion mean
 * something — the first proves the write path is genuinely reachable in this setup.
 */
class AuditNoDuplicateRowTest {

    private val activityRecorder = mockk<ActivityRecorder>(relaxed = true)
    private val jwtTokenProvider = mockk<JwtTokenProvider>()
    // Always admits: these tests are about the filter, not the dedupe window.
    private val viewLogDeduper = mockk<ViewLogDeduper> { coEvery { shouldRecord(any(), any(), any()) } returns true }
    private val filter = AuditLogWebFilter(activityRecorder, jwtTokenProvider, viewLogDeduper, DefaultObservationPolicy(), object : GeoLocator { override suspend fun locate(ipAddress: String?) = GeoLocation.UNKNOWN })

    private val tenantId = "farmerxential-org"
    private val userId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        every { jwtTokenProvider.validateToken(any()) } returns true
        every { jwtTokenProvider.getTenantIdFromToken(any()) } returns tenantId
        every { jwtTokenProvider.getUserIdFromToken(any()) } returns userId.toString()
    }

    private fun reviewRequest() = MockServerWebExchange.from(
        MockServerHttpRequest
            .patch("/api/v1/admin-dashboard/farmers/7830aa3f-257e-44bf-a195-9b349366ea4d/review")
            .header("Authorization", "Bearer a-token-the-stub-accepts")
            .header("User-Agent", "test-agent"),
    )

    /** Completes immediately, standing in for the handler. */
    private val chain = WebFilterChain { Mono.empty() }

    @Test
    fun `the filter records when no service has handled the action`() {
        val exchange = reviewRequest()

        filter.filter(exchange, chain).block()

        // Proves the write path is reachable in this setup — without which the test below would
        // pass for the wrong reason.
        coVerify(exactly = 1) { activityRecorder.record(tenantId, any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `the filter writes nothing when a service already recorded the action`() {
        val exchange = reviewRequest()
        exchange.attributes[ActivityRecorder.HANDLED_ATTRIBUTE] = true

        filter.filter(exchange, chain).block()

        coVerify(exactly = 0) { activityRecorder.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }
}

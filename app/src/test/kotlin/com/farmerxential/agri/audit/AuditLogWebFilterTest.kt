package com.farmerxential.agri.audit

import com.farmerxential.agri.modules.audit.controller.AuditLogWebFilter
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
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

    private lateinit var auditLogService: AuditLogService
    private lateinit var jwtTokenProvider: JwtTokenProvider
    private lateinit var filter: AuditLogWebFilter
    private lateinit var chain: WebFilterChain

    @BeforeEach
    fun setUp() {
        auditLogService = mockk()
        jwtTokenProvider = mockk()
        filter = AuditLogWebFilter(auditLogService, jwtTokenProvider)
        chain = mockk()
        every { chain.filter(any()) } returns Mono.empty()
        coEvery { auditLogService.recordLog(any(), any()) } returns mockk()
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
            auditLogService.recordLog(
                tenantId.toString(),
                match<CreateAuditLogRequest> {
                    it.userId == userId && it.action == "POST" && it.resource == "farmers/$userId/verify" && it.status == "SUCCESS"
                }
            )
        }
    }

    @Test
    fun `does not audit GET requests`() = runTest {
        val exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/farmers"))
        exchange.response.statusCode = HttpStatus.OK

        filter.filter(exchange, chain).block()

        coVerify(exactly = 0) { auditLogService.recordLog(any(), any()) }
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

        coVerify(exactly = 0) { auditLogService.recordLog(any(), any()) }
    }
}

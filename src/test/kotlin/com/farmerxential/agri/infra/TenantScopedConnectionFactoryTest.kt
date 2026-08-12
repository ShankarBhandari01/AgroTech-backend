package com.farmerxential.agri.infra

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.infra.database.config.TenantScopedConnectionFactory
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.test.runTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactory
import io.r2dbc.spi.Result
import io.r2dbc.spi.Statement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import org.springframework.security.core.context.SecurityContextImpl
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.test.StepVerifier
import java.util.UUID

/**
 * Until row-level-security policies exist, nothing in the running application reads
 * `app.tenant_id` — so these assertions are the only evidence the stamping works at all. They are
 * about the two failure modes that would matter once the policies land: the wrong tenant on a
 * connection, and a pooled connection inheriting the previous borrower's tenant.
 */
class TenantScopedConnectionFactoryTest {

    private val tenantId = UUID.randomUUID()
    private val userId = UUID.randomUUID()

    private fun boundValues(): MutableList<String> = mutableListOf()

    /** A connection that records the tenant bound to the `set_config` statement. */
    private fun connectionRecording(into: MutableList<String>, scopes: MutableList<String> = mutableListOf()): Connection {
        val statement = mockk<Statement>()
        every { statement.bind(0, any<String>()) } answers {
            into += secondArg<String>()
            statement
        }
        every { statement.bind(1, any<String>()) } answers {
            scopes += secondArg<String>()
            statement
        }
        val result = mockk<Result>()
        every { result.map(any<java.util.function.BiFunction<io.r2dbc.spi.Row, io.r2dbc.spi.RowMetadata, Any>>()) } returns Flux.empty()
        every { statement.execute() } returns Flux.just(result)

        val connection = mockk<Connection>()
        every { connection.createStatement(any()) } returns statement
        every { connection.close() } returns Mono.empty()
        return connection
    }

    private fun factoryOver(connection: Connection): TenantScopedConnectionFactory {
        val delegate = mockk<ConnectionFactory>()
        every { delegate.create() } returns Mono.just(connection)
        every { delegate.metadata } returns mockk()
        return TenantScopedConnectionFactory(delegate)
    }

    private fun authFor(tenant: String): JwtAuthenticationToken {
        val jwt = Jwt.withTokenValue("t")
            .header("alg", "none")
            .subject(userId.toString())
            .claim("tenantId", tenant)
            .build()
        return JwtAuthenticationToken(jwt, emptyList())
    }

    @Test
    fun `stamps the authenticated tenant onto the connection`() {
        val bound = boundValues()
        val factory = factoryOver(connectionRecording(bound))

        StepVerifier.create(
            Mono.from(factory.create())
                .contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(SecurityContextImpl(authFor(tenantId.toString())))))
        ).expectNextCount(1).verifyComplete()

        assertEquals(listOf(tenantId.toString()), bound)
    }

    @Test
    fun `stamps empty when there is no authenticated request context`() {
        val bound = boundValues()
        val factory = factoryOver(connectionRecording(bound))

        // No security context at all — a background job, or an unauthenticated endpoint.
        StepVerifier.create(Mono.from(factory.create())).expectNextCount(1).verifyComplete()

        // Empty rather than absent: a pooled connection must never keep the last borrower's tenant,
        // and once policies exist an empty tenant matches no row.
        assertEquals(listOf(""), bound)
    }

    @Test
    fun `stamps empty when the tenant claim is not a uuid`() {
        val bound = boundValues()
        val factory = factoryOver(connectionRecording(bound))

        StepVerifier.create(
            Mono.from(factory.create())
                .contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(SecurityContextImpl(authFor("some-slug")))))
        ).expectNextCount(1).verifyComplete()

        assertEquals(listOf(""), bound)
    }

    @Test
    fun `a reused connection is restamped, never inheriting the previous tenant`() {
        val bound = boundValues()
        val connection = connectionRecording(bound)
        val factory = factoryOver(connection)
        val second = UUID.randomUUID()

        StepVerifier.create(
            Mono.from(factory.create())
                .contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(SecurityContextImpl(authFor(tenantId.toString())))))
        ).expectNextCount(1).verifyComplete()

        // Same underlying connection handed to a different tenant, as the pool would do.
        StepVerifier.create(
            Mono.from(factory.create())
                .contextWrite(ReactiveSecurityContextHolder.withSecurityContext(Mono.just(SecurityContextImpl(authFor(second.toString())))))
        ).expectNextCount(1).verifyComplete()

        assertEquals(listOf(tenantId.toString(), second.toString()), bound)
        verify(exactly = 2) {
            connection.createStatement(
                "SELECT set_config('app.tenant_id', \$1, false), set_config('app.platform_scope', \$2, false)"
            )
        }
    }

    @Test
    fun `a connection that cannot be stamped is closed rather than handed out`() {
        val statement = mockk<Statement>()
        every { statement.bind(0, any<String>()) } returns statement
        every { statement.bind(1, any<String>()) } returns statement
        every { statement.execute() } returns Flux.error(RuntimeException("boom"))
        val connection = mockk<Connection>()
        every { connection.createStatement(any()) } returns statement
        every { connection.close() } returns Mono.empty()

        StepVerifier.create(Mono.from(factoryOver(connection).create())).verifyErrorMessage("boom")

        // Returning it unstamped is what would let the next borrower inherit a stale tenant.
        verify(exactly = 1) { connection.close() }
    }

    @Test
    fun `background work stamps the tenant it declared`() = runTest {
        val bound = boundValues()
        val factory = factoryOver(connectionRecording(bound))
        val declared = UUID.randomUUID()

        // No security context at all — this is what a queue consumer or event listener looks like.
        TenantContext.withTenant(declared.toString()) {
            factory.create().awaitFirstOrNull()
        }

        assertEquals(listOf(declared.toString()), bound)
    }

    @Test
    fun `a declared tenant that is not a uuid stamps nothing`() = runTest {
        val bound = boundValues()
        val factory = factoryOver(connectionRecording(bound))

        TenantContext.withTenant("not-a-uuid") {
            factory.create().awaitFirstOrNull()
        }

        assertEquals(listOf(""), bound)
    }

    @Test
    fun `platform scope is stamped only where it was declared`() = runTest {
        val bound = boundValues()
        val scopes = boundValues()
        val factory = factoryOver(connectionRecording(bound, scopes))

        TenantContext.withPlatformScope { factory.create().awaitFirstOrNull() }
        factory.create().awaitFirstOrNull()

        // On for the declared span, off immediately after — a pooled connection must never carry
        // "see every tenant" over to its next borrower.
        assertEquals(listOf("on", ""), scopes)
    }

    @Test
    fun `an unauthenticated principal is treated as no tenant`() {
        val bound = boundValues()
        val factory = factoryOver(connectionRecording(bound))

        StepVerifier.create(
            Mono.from(factory.create()).contextWrite(
                ReactiveSecurityContextHolder.withSecurityContext(
                    Mono.just(SecurityContextImpl(UsernamePasswordAuthenticationToken("anonymous", "n/a", emptyList())))
                )
            )
        ).expectNextCount(1).verifyComplete()

        assertEquals(listOf(""), bound)
    }
}

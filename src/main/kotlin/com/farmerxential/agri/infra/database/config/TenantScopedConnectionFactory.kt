package com.farmerxential.agri.infra.database.config

import com.farmerxential.agri.core.security.CurrentUser
import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactory
import org.reactivestreams.Publisher
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.context.annotation.Configuration
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import reactor.core.publisher.Mono
import java.util.UUID

/**
 * Stamps every database connection with the tenant the current request belongs to, as the Postgres
 * run-time parameter `app.tenant_id`.
 *
 * This is step one of moving tenant isolation out of hand-written `WHERE tenant_id = :t` clauses and
 * into the database. On its own it changes nothing: no table has a row-level-security policy yet, so
 * the parameter is set and read by no one. That is deliberate — the plumbing is the part that can be
 * landed, exercised and reverted independently, and the policies are the part that changes what
 * queries return.
 *
 * ### Why on every checkout, including when there is no tenant
 *
 * Connections are pooled. A connection that kept the last borrower's `app.tenant_id` would serve the
 * next request under the wrong tenant — the exact failure RLS exists to prevent, and a far harder
 * one to see than a missing WHERE clause. Rather than reset on release (which needs a Connection
 * wrapper, and silently does nothing if a close path is missed), the value is written on every
 * acquisition, unconditionally. No borrower can observe a value it did not set.
 *
 * Requests with no authenticated user — login, tenant sign-up, health — and background work with no
 * request context at all get the empty string. Empty is not a tenant: once policies exist it matches
 * no row, so the fail state is "sees nothing", not "sees everything".
 *
 * ponytail: costs one extra round-trip per connection acquisition. Measure before optimising; if it
 * matters, the fix is to skip the statement when the tenant is unchanged from the last borrower,
 * which needs per-connection state and is only worth it with evidence.
 */
class TenantScopedConnectionFactory(
    private val delegate: ConnectionFactory,
) : ConnectionFactory by delegate {

    override fun create(): Publisher<out Connection> =
        Mono.from(delegate.create()).flatMap { connection ->
            currentTenantId()
                .defaultIfEmpty(NO_TENANT)
                .flatMap { tenantId -> applyTenant(connection, tenantId).thenReturn(connection) }
                // A connection that could not be stamped must not be handed out; returning it to
                // the pool unstamped is what would let the next borrower inherit a stale tenant.
                .onErrorResume { error -> Mono.from(connection.close()).then(Mono.error(error)) }
        }

    private fun applyTenant(connection: Connection, tenantId: String): Mono<Void> =
        Mono.from(
            connection.createStatement("SELECT set_config('app.tenant_id', $1, false)")
                .bind(0, tenantId)
                .execute()
        ).flatMap { result ->
            // The result has to be consumed or the statement is never actually run.
            Mono.from(result.map { _, _ -> Unit }).then()
        }.then()

    /**
     * The tenant from the request's JWT, or empty when there is no authenticated context.
     *
     * The claim is read as a UUID and discarded if it is not one. It always is — both token-issuing
     * paths mint it from `user.tenantId` — but this runs underneath every query in the application,
     * so it resolves the value without touching the database. A lookup here (to turn a slug into an
     * id, say) would need a connection, and acquiring one is what this code is inside of.
     */
    private fun currentTenantId(): Mono<String> =
        ReactiveSecurityContextHolder.getContext()
            .mapNotNull<String> { context ->
                val raw = CurrentUser.from(context.authentication)?.tenantId ?: return@mapNotNull null
                val parsed = runCatching { UUID.fromString(raw) }.getOrNull()
                if (parsed == null) {
                    logger.warn("JWT tenantId claim is not a UUID; leaving app.tenant_id unset for this connection")
                    null
                } else {
                    parsed.toString()
                }
            }
            .onErrorResume { Mono.empty() }

    private companion object {
        val logger = LoggerFactory.getLogger(TenantScopedConnectionFactory::class.java)
        const val NO_TENANT = ""
    }
}

/**
 * Wraps whatever `ConnectionFactory` Boot built — pool settings, driver, credentials and all —-
 * rather than defining one, so `spring.r2dbc.*` stays the single place any of that is configured.
 */
@Configuration
class TenantScopedConnectionFactoryConfig : BeanPostProcessor {
    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any =
        if (bean is ConnectionFactory && bean !is TenantScopedConnectionFactory) {
            TenantScopedConnectionFactory(bean)
        } else {
            bean
        }
}

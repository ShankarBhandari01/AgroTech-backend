package com.farmerxential.agri.infra.database.config

import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.core.security.TenantContext
import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactory
import org.reactivestreams.Publisher
import org.slf4j.LoggerFactory
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import reactor.core.publisher.Mono
import java.util.UUID

class TenantScopedConnectionFactory(
    private val delegate: ConnectionFactory,
) : ConnectionFactory by delegate {

    override fun create(): Publisher<out Connection> =
        Mono.from(delegate.create()).flatMap { connection ->
            currentTenantId()
                .defaultIfEmpty(NO_TENANT)
                .flatMap { tenantId -> applyScope(connection, tenantId).thenReturn(connection) }
                // A connection that could not be stamped must not be handed out; returning it to
                // the pool unstamped is what would let the next borrower inherit a stale tenant.
                .onErrorResume { error -> Mono.from(connection.close()).then(Mono.error(error)) }
        }

    /**
     * Both parameters in one statement, so declaring a scope still costs a single round-trip. Both
     * are written every time for the same reason: a pooled connection must never carry either value
     * over to its next borrower, and platform scope leaking would be the worse of the two.
     */
    private fun applyScope(connection: Connection, tenantId: String): Mono<Void> =
        Mono.deferContextual { context ->
            val platform = context.getOrDefault(TenantContext.PLATFORM_SCOPE_KEY, false) ?: false
            Mono.from(
                connection.createStatement(
                    "SELECT set_config('app.tenant_id', $1, false), set_config('app.platform_scope', $2, false)"
                )
                    .bind(0, tenantId)
                    .bind(1, if (platform) PLATFORM_SCOPE_ON else "")
                    .execute()
            ).flatMap { result ->
                // The result has to be consumed or the statement is never actually run.
                Mono.from(result.map { _, _ -> Unit }).then()
            }.then()
        }

    /**
     * The tenant this work acts for: whatever [TenantContext.withTenant] declared, else the
     * request's JWT, else nothing.
     *
     * Explicit first. Background work that has said which tenant it is acting for means it, and
     * there is no request identity to disagree with; inside a request nothing sets the key, so the
     * two never compete.
     *
     * The claim is read as a UUID and discarded if it is not one. It always is — both token-issuing
     * paths mint it from `user.tenantId` — but this runs underneath every query in the application,
     * so it resolves the value without touching the database. A lookup here (to turn a slug into an
     * id, say) would need a connection, and acquiring one is what this code is inside of.
     */
    private fun currentTenantId(): Mono<String> =
        Mono.deferContextual { context ->
            val declared = if (context.hasKey(TenantContext.KEY)) context.get<String>(TenantContext.KEY) else null
            if (declared != null) Mono.justOrEmpty(asUuid(declared)) else tenantFromSecurityContext()
        }

    private fun tenantFromSecurityContext(): Mono<String> =
        ReactiveSecurityContextHolder.getContext()
            .mapNotNull<String> { context -> asUuid(CurrentUser.from(context.authentication)?.tenantId) }
            .onErrorResume { Mono.empty() }

    /** Null for anything that is not a UUID, so a malformed value stamps nothing rather than guessing. */
    private fun asUuid(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val parsed = runCatching { UUID.fromString(raw) }.getOrNull()
        if (parsed == null) logger.warn("Tenant value is not a UUID; leaving app.tenant_id unset for this connection")
        return parsed?.toString()
    }

    private companion object {
        val logger = LoggerFactory.getLogger(TenantScopedConnectionFactory::class.java)
        const val NO_TENANT = ""

        /** Matched literally by every policy's platform-scope branch. */
        const val PLATFORM_SCOPE_ON = "on"
    }
}

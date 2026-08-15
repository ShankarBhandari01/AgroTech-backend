package com.farmerxential.agri.core.security

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.withContext
import reactor.util.context.Context
import kotlin.coroutines.coroutineContext

/**
 * States which tenant a piece of work acts for, when there is no request to infer it from.
 *
 * Inside a request the tenant comes from the JWT and nothing needs to say it out loud. Background
 * work — queue consumers, event listeners, scheduled jobs — has no request and no security context,
 * so `TenantScopedConnectionFactory` would stamp its connections with no tenant at all. That is safe
 * (it sees nothing) but useless: any table under row-level security becomes unreadable and
 * unwritable to it, which is why farmer_profiles and farmer_predictions are still uncovered.
 *
 * There is deliberately no ambient default and no "system tenant". Work that spans tenants — the
 * outbox sweeper, media cleanup, shift retention — is not work for one tenant, and giving it a
 * borrowed identity would hide that. Those need a different answer.
 *
 * Values live in the Reactor context rather than a ThreadLocal because that is what survives the
 * hop into R2DBC: kotlinx-coroutines-reactor injects the coroutine's [ReactorContext] into every
 * Publisher subscribed from within it, which is how the connection factory sees it.
 */
object TenantContext {

    /** Reactor context key. Namespaced so it cannot collide with Spring's own entries. */
    const val KEY = "agri.tenantId"

    /** Reactor context key for [withPlatformScope]. */
    const val PLATFORM_SCOPE_KEY = "agri.platformScope"

    /**
     * Runs [block] with [tenantId] established for every database connection acquired inside it,
     * including from suspend calls further down. Restores whatever was there before on the way out.
     */
    suspend fun <T> withTenant(tenantId: String, block: suspend () -> T): T {
        val existing = currentCoroutineContext()[ReactorContext]?.context ?: Context.empty()
        return withContext(ReactorContext(existing.put(KEY, tenantId))) { block() }
    }

    /**
     * The tenant this coroutine is acting for: whatever [withTenant] declared, else the request's
     * JWT, else null.
     *
     * Same precedence as TenantScopedConnectionFactory uses when stamping `app.tenant_id`, so a
     * cache key and the database connection that would answer a miss always agree on who is asking.
     */
    suspend fun currentOrNull(): String? {
        val declared = currentCoroutineContext()[ReactorContext]?.context
            ?.let { if (it.hasKey(KEY)) it.get<String>(KEY) else null }
        return declared ?: CurrentUserContext.getOrNull()?.tenantId
    }

    /**
     * Runs [block] with tenant isolation switched OFF for the connections it acquires.
     *
     * This is a deliberate hole and is meant to be greppable. Three kinds of work genuinely need it
     * and none of them can be expressed as "acting for tenant X":
     *
     *   * the sweepers — outbox, media cleanup, shift retention — whose whole job is to scan every
     *     tenant's rows and which cannot even learn which tenants have work without reading first
     *   * redeeming an activation or reset link, where the token hash is the only thing known and
     *     the tenant is a column on the row being looked up
     *
     * Everything inside sees every tenant, so it must be the smallest possible span: find the work,
     * then hand each item to [withTenant]. Do not wrap a whole job body in it out of convenience.
     */
    suspend fun <T> withPlatformScope(block: suspend () -> T): T {
        val existing = currentCoroutineContext()[ReactorContext]?.context ?: Context.empty()
        return withContext(ReactorContext(existing.put(PLATFORM_SCOPE_KEY, true))) { block() }
    }
}

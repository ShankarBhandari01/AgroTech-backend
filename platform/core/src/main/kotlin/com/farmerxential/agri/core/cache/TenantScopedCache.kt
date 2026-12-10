package com.farmerxential.agri.core.cache

import com.farmerxential.agri.core.security.TenantContext
import org.springframework.stereotype.Component
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import java.time.Duration

/**
 * Cache-aside for data that belongs to one organisation.
 *
 * Redis has no row-level security. Every tenant-scoped table in this application is isolated by a
 * policy the database enforces, and a cache sits entirely outside that: a value stored under a
 * natural key like "overview" is served to whichever tenant asks next. Nothing would catch it —
 * not a policy, not a test, not the type system — and it would undo the isolation work exactly
 * where it is least visible.
 *
 * So the tenant is not a parameter callers may pass. It is read from the same place, and with the
 * same precedence, that TenantScopedConnectionFactory uses to stamp `app.tenant_id`: whatever
 * `withTenant` declared, else the request's JWT. The key a caller supplies is namespaced beneath it
 * and cannot escape.
 *
 * With no tenant in context — an unauthenticated request, a job that never declared one — nothing
 * is cached and the loader runs. That is deliberate: a shared "no tenant" bucket is precisely the
 * bucket that would leak.
 */
@Component
class TenantScopedCache(
    private val delegate: CacheService,
) {

    suspend fun <T : Any> getOrLoad(
        cacheName: String,
        key: String,
        ttl: Duration,
        type: TypeReference<T>,
        loader: suspend () -> T,
    ): T {
        val tenant = TenantContext.currentOrNull() ?: return loader()
        return delegate.getOrLoad(cacheName, "$tenant:$key", ttl, type, loader)
    }

    /** Drops one entry for the CURRENT tenant. Another tenant's copy of [key] is untouched. */
    suspend fun evict(cacheName: String, key: String) {
        val tenant = TenantContext.currentOrNull() ?: return
        delegate.evict(cacheName, "$tenant:$key")
    }
}

/** `cache.getOrLoad(DASHBOARD_CACHE, "overview", ttl) { build() }` — scoped to the caller's tenant. */
suspend inline fun <reified T : Any> TenantScopedCache.getOrLoad(
    cacheName: String,
    key: String,
    ttl: Duration,
    noinline loader: suspend () -> T,
): T = getOrLoad(cacheName, key, ttl, jacksonTypeRef<T>(), loader)

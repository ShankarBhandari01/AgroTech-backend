package com.farmerxential.agri.core.observability

import kotlinx.coroutines.reactive.awaitFirstOrNull
import org.redisson.api.RedissonClient
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * Suppresses repeat views of the same record by the same person within a short window.
 *
 * Without this, a reviewer clicking between tabs writes a row per click and a polling dashboard
 * writes one per poll — dozens a minute describing a single act of looking at something.
 *
 * ## Why Redis rather than the cache service
 *
 * `CacheService` exposes `getOrLoad`/`evict`/`clear`. `getOrLoad` returns a value but never reveals
 * whether it was a hit or a miss, and "is this the first view in the window" is exactly a
 * hit-or-miss question. Redisson's `trySet` answers it directly: it returns true only when the key
 * was absent, atomically, which also makes it correct across both application replicas where an
 * in-memory guard would not be.
 *
 * ## Why the key carries the tenant
 *
 * Every audit row is tenant-scoped, and so is this. Ids here are UUIDs, so a collision between
 * tenants is practically impossible today — but that is a property of the id format rather than one
 * anything enforces, and this codebase namespaces per-tenant Redis state by tenant on principle
 * (see TenantScopedCache: "Redis has no row-level security"). If an entity key ever became a slug
 * or a per-tenant sequence, an unprefixed key would silently start suppressing one tenant's views
 * because another tenant looked at a record with the same identifier — surfacing as "views
 * sometimes go missing", which is close to unfalsifiable in production.
 */
@Component
class ViewLogDeduper(redissonClient: RedissonClient) {

    private val reactiveClient = redissonClient.reactive()

    /**
     * True when this view should be recorded — that is, when no view of [resourcePath] by this
     * [userId] in this [tenantId] has been seen inside [WINDOW].
     *
     * Fails OPEN: if Redis is unreachable this returns true and the view is recorded. A duplicate
     * row is a smaller loss than a missing one, and the audit trail should degrade toward keeping
     * too much rather than silently keeping nothing.
     */
    suspend fun shouldRecord(tenantId: String, userId: String, resourcePath: String): Boolean {
        val key = "audit:view:$tenantId:$userId:$resourcePath"
        return runCatching {
            reactiveClient.getBucket<String>(key)
                .setIfAbsent("1", Duration.ofSeconds(WINDOW_SECONDS))
                .awaitFirstOrNull() ?: false
        }.getOrDefault(true)
    }

    private companion object {
        /** Long enough to collapse a tab-switching burst, short enough that a genuine revisit lands. */
        const val WINDOW_SECONDS = 60L
    }
}

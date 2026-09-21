package com.farmerxential.agri.cache

import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import com.fasterxml.jackson.core.type.TypeReference
import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.security.TenantContext
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration

/**
 * Redis has no row-level security, so these assertions are the only thing standing between a cache
 * and the isolation the database enforces everywhere else. They are about one question: can a value
 * stored for one organisation ever be handed to another?
 */
class TenantScopedCacheTest {

    private val ttl = Duration.ofMinutes(1)

    /** Records the keys it is asked for and serves whatever was stored under them. */
    private class RecordingCache : CacheService {
        val keys = mutableListOf<String>()
        val store = mutableMapOf<String, Any>()

        @Suppress("UNCHECKED_CAST")
        override suspend fun <T : Any> getOrLoad(
            cacheName: String,
            key: String,
            ttl: Duration,
            type: TypeReference<T>,
            loader: suspend () -> T,
        ): T {
            keys += "$cacheName/$key"
            return store.getOrPut("$cacheName/$key") { loader() } as T
        }

        override suspend fun evict(cacheName: String, key: String) { store.remove("$cacheName/$key") }
        override suspend fun clear(cacheName: String) = store.clear()
    }

    @Test
    fun `the tenant is part of the key, so two tenants never share an entry`() = runTest {
        val delegate = RecordingCache()
        val cache = TenantScopedCache(delegate)

        val a = TenantContext.withTenant("11111111-1111-1111-1111-111111111111") {
            cache.getOrLoad("dash", "overview", ttl, jacksonTypeRef<String>()) { "tenant-a-figures" }
        }
        val b = TenantContext.withTenant("22222222-2222-2222-2222-222222222222") {
            cache.getOrLoad("dash", "overview", ttl, jacksonTypeRef<String>()) { "tenant-b-figures" }
        }

        // Same caller-supplied key, different stored entries.
        assertEquals("tenant-a-figures", a)
        assertEquals("tenant-b-figures", b)
        assertEquals(
            listOf(
                "dash/11111111-1111-1111-1111-111111111111:overview",
                "dash/22222222-2222-2222-2222-222222222222:overview",
            ),
            delegate.keys,
        )
    }

    @Test
    fun `a second read for the same tenant is served from the cache`() = runTest {
        val delegate = RecordingCache()
        val cache = TenantScopedCache(delegate)
        var loads = 0

        repeat(2) {
            TenantContext.withTenant("11111111-1111-1111-1111-111111111111") {
                cache.getOrLoad("dash", "overview", ttl, jacksonTypeRef<String>()) { loads++; "figures" }
            }
        }

        assertEquals(1, loads, "the second read should not have run the loader")
    }

    @Test
    fun `with no tenant in context nothing is cached`() = runTest {
        val delegate = RecordingCache()
        val cache = TenantScopedCache(delegate)
        var loads = 0

        repeat(2) { cache.getOrLoad("dash", "overview", ttl, jacksonTypeRef<String>()) { loads++; "figures" } }

        // A shared "no tenant" bucket is exactly the bucket that would leak, so there isn't one:
        // the loader runs every time and the delegate is never touched.
        assertEquals(2, loads)
        assertTrue(delegate.keys.isEmpty(), "nothing should reach the cache without a tenant")
    }

    @Test
    fun `evicting one tenant leaves another tenant's copy alone`() = runTest {
        val delegate = RecordingCache()
        val cache = TenantScopedCache(delegate)
        val a = "11111111-1111-1111-1111-111111111111"
        val b = "22222222-2222-2222-2222-222222222222"

        TenantContext.withTenant(a) { cache.getOrLoad("dash", "overview", ttl, jacksonTypeRef<String>()) { "a" } }
        TenantContext.withTenant(b) { cache.getOrLoad("dash", "overview", ttl, jacksonTypeRef<String>()) { "b" } }
        TenantContext.withTenant(a) { cache.evict("dash", "overview") }

        assertEquals(null, delegate.store["dash/$a:overview"])
        assertEquals("b", delegate.store["dash/$b:overview"])
    }
}

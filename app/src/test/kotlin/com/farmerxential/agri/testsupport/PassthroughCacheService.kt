package com.farmerxential.agri.testsupport

import com.farmerxential.agri.core.cache.CacheService
import com.fasterxml.jackson.core.type.TypeReference
import java.time.Duration

/**
 * A [CacheService] that never caches: every `getOrLoad` runs its loader.
 *
 * Used so that adding a cache to a service does not quietly turn its unit tests into assertions
 * about a mock. A `mockk(relaxed = true)` in this position would return a fabricated value from
 * `getOrLoad` and the loader — the actual behaviour under test — would never run, leaving a green
 * suite that proves nothing.
 *
 * Evictions are counted rather than ignored, so a test can assert a write invalidated something
 * without needing Redis.
 */
class PassthroughCacheService : CacheService {

    val evicted = mutableListOf<Pair<String, String>>()
    val cleared = mutableListOf<String>()

    override suspend fun <T : Any> getOrLoad(
        cacheName: String,
        key: String,
        ttl: Duration,
        type: TypeReference<T>,
        loader: suspend () -> T,
    ): T = loader()

    override suspend fun evict(cacheName: String, key: String) {
        evicted += cacheName to key
    }

    override suspend fun clear(cacheName: String) {
        cleared += cacheName
    }
}

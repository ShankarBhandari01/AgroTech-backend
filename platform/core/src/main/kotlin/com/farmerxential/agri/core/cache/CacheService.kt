package com.farmerxential.agri.core.cache

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import java.time.Duration

/**
 * Application-wide, non-blocking cache-aside port. Business/infra code depends on this abstraction —
 * never on the concrete Redis/Redisson adapter — so the backing store can change (Redis, in-memory,
 * a two-tier near-cache) without touching call sites.
 *
 * Prefer the reified [getOrLoad] extension below at call sites; the [TypeReference] overload exists
 * so the adapter can build a typed codec for serialization.
 *
 * A [TypeReference] rather than a `Class`, because `T::class.java` for `T = List<Foo>` is the raw
 * `java.util.List` — the element type is erased, Jackson decodes every element as a LinkedHashMap,
 * and the unchecked cast back to `List<Foo>` succeeds. The failure then surfaces somewhere else
 * entirely, as a ClassCastException inside whatever first touches an element.
 */
interface CacheService {

    /**
     * Returns the cached value for [key] within [cacheName], or invokes [loader], stores the result
     * with a per-entry [ttl], and returns it. A [loader] failure propagates and is **not** cached.
     */
    suspend fun <T : Any> getOrLoad(
        cacheName: String,
        key: String,
        ttl: Duration,
        type: TypeReference<T>,
        loader: suspend () -> T,
    ): T

    /** Removes a single entry. No-op if absent. */
    suspend fun evict(cacheName: String, key: String)

    /** Drops every entry in [cacheName]. */
    suspend fun clear(cacheName: String)
}

/** Ergonomic call site: `cache.getOrLoad("weather_cache", key, ttl) { loadFromApi() }`. */
suspend inline fun <reified T : Any> CacheService.getOrLoad(
    cacheName: String,
    key: String,
    ttl: Duration,
    noinline loader: suspend () -> T,
): T = getOrLoad(cacheName, key, ttl, jacksonTypeRef<T>(), loader)

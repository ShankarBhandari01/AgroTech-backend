package com.farmerxential.agri.infra.redis

import com.farmerxential.agri.core.cache.CacheService
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactor.awaitSingle
import org.redisson.api.RedissonClient
import org.redisson.api.RedissonReactiveClient
import org.redisson.codec.TypedJsonJacksonCodec
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Non-blocking cache-aside helper backed by Redisson's Reactive API ([RMapCache] with per-entry TTL).
 *
 * Why this instead of Spring's `@Cacheable`: Spring's cache abstraction (and Redisson's
 * `RedissonSpringCacheManager`) are AOP/blocking and have **no support for Kotlin `suspend`
 * functions** — the interceptor caches a coroutine `Continuation`/state marker rather than the real
 * value, so declarative caching silently no-ops on a WebFlux/coroutine stack. An explicit cache-aside
 * over the reactive client is the industry-standard pattern here: fully non-blocking and predictable.
 *
 * This is the Redis adapter for the [CacheService] port — inject the port, not this class.
 */
@Component
class ReactiveRedisCache(
    redissonClient: RedissonClient,
    private val objectMapper: ObjectMapper,
) : CacheService {
    private val logger = LoggerFactory.getLogger(ReactiveRedisCache::class.java)
    private val redisson: RedissonReactiveClient = redissonClient.reactive()

    /**
     * Returns the cached value for [key] in [cacheName], or invokes [loader], stores the result with
     * [ttl] (per-entry), and returns it. [loader] failures propagate to the caller and are **not**
     * cached, so a transient upstream error never poisons the cache with a fallback value.
     */
    override suspend fun <T : Any> getOrLoad(
        cacheName: String,
        key: String,
        ttl: Duration,
        type: TypeReference<T>,
        loader: suspend () -> T,
    ): T {
        val cache = redisson.getMapCache<String, T>(cacheName, mapCodec(type, objectMapper))
        runCatching { cache.get(key).awaitFirstOrNull() }
            .onFailure { logger.warn("Cache read failed for {}:{} — falling through to loader: {}", cacheName, key, it.message) }
            .getOrNull()
            ?.let { return it }

        val value = loader()
        runCatching { cache.fastPut(key, value, ttl.toMillis(), TimeUnit.MILLISECONDS).awaitSingle() }
            .onFailure { logger.warn("Cache write failed for {}:{}: {}", cacheName, key, it.message) }
        return value
    }

    /** Removes a single entry. Safe no-op if absent. */
    override suspend fun evict(cacheName: String, key: String) {
        // Same codec as [getOrLoad], or the key hashes to different bytes and the removal misses.
        runCatching { redisson.getMapCache<String, Any>(cacheName, mapCodec(jacksonTypeRef<Any>(), objectMapper)).fastRemove(key).awaitSingle() }
            .onFailure { logger.warn("Cache evict failed for {}:{}: {}", cacheName, key, it.message) }
    }

    /** Drops the entire cache. */
    override suspend fun clear(cacheName: String) {
        runCatching { redisson.getMapCache<String, Any>(cacheName).delete().awaitSingle() }
            .onFailure { logger.warn("Cache clear failed for {}: {}", cacheName, it.message) }
    }
}

/**
 * Codec for an `RMapCache<String, V>`.
 *
 * Two separate traps live here, and only the first was closed before.
 *
 * The three-argument overload is the only one that binds the *map* value type.
 * `TypedJsonJacksonCodec(v, mapper)` looks right and is not: it fills `mapKeyClass`, leaves
 * `mapValueClass` null, and the map value decoder falls back to untyped Jackson.
 *
 * And the value type must be a [TypeReference], not a `Class`. A Class cannot express
 * `List<Foo>` — the best a caller can pass is the raw `java.util.List`, which leaves Jackson with
 * no element type and decodes every element as a LinkedHashMap. Both mistakes produce the same
 * symptom, a ClassCastException from a LinkedHashMap at the point of first use, which is why the
 * Class overload is gone rather than merely discouraged.
 */
internal fun mapCodec(valueType: TypeReference<*>, mapper: ObjectMapper) =
    TypedJsonJacksonCodec(jacksonTypeRef<String>(), valueType, mapper)

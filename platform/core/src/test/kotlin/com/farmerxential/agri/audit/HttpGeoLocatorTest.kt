package com.farmerxential.agri.audit

import com.fasterxml.jackson.core.type.TypeReference
import com.farmerxential.agri.contracts.observability.GeoLocation
import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.observability.HttpGeoLocator
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import java.time.Duration

/**
 * The geolocation lookup, and — mostly — the ways it is required NOT to matter.
 *
 * This is the least important column on an audit row and the only one that depends on a third
 * party. Everything here exists to keep those two facts aligned: a provider that is slow, down,
 * rate-limited or simply wrong must cost a city name and nothing else. A row that was never written
 * because someone else's server was unavailable would be a far worse outcome than a row with no
 * location on it.
 */
class HttpGeoLocatorTest {

    /** Never reached in these tests — every case is answered before a request would be made. */
    private val webClientBuilder: WebClient.Builder = WebClient.builder()

    private val cache = object : CacheService {
        var loads = 0
        val stored = mutableMapOf<String, Any>()

        @Suppress("UNCHECKED_CAST")
        override suspend fun <T : Any> getOrLoad(
            cacheName: String,
            key: String,
            ttl: Duration,
            type: TypeReference<T>,
            loader: suspend () -> T,
        ): T = stored.getOrPut(key) { loads++; loader() } as T

        override suspend fun evict(cacheName: String, key: String) { stored.remove(key) }
        override suspend fun clear(cacheName: String) { stored.clear() }
    }

    private fun locator(enabled: Boolean = true) = HttpGeoLocator(
        webClientBuilder = webClientBuilder,
        cache = cache,
        circuitBreakerRegistry = CircuitBreakerRegistry.ofDefaults(),
        timeLimiterRegistry = TimeLimiterRegistry.ofDefaults(),
        baseUrl = "http://localhost:1/unreachable",
        enabled = enabled,
        ttl = Duration.ofDays(30),
    )

    @Test
    fun `an absent or blank address is unknown, without asking anyone`() = runTest {
        val results = listOf(locator().locate(null), locator().locate(""), locator().locate("   "))

        assertThat(results).allMatch { it == GeoLocation.UNKNOWN }
        assertThat(cache.loads).describedAs("no lookup attempted").isZero()
    }

    /**
     * A private or loopback address is what a request that never crossed the proxy looks like.
     * There is nothing to learn from asking, and asking spends a quota that a free tier meters.
     */
    @Test
    fun `private and loopback addresses are not sent to the provider`() = runTest {
        val private = listOf("127.0.0.1", "::1", "10.0.0.4", "192.168.1.20", "172.16.0.9", "169.254.1.1")

        private.forEach {
            assertThat(locator().locate(it)).describedAs(it).isEqualTo(GeoLocation.UNKNOWN)
        }
        assertThat(cache.loads).describedAs("no lookup attempted for any private address").isZero()
    }

    /**
     * The switch exists because every address sent to a third party is a processor relationship
     * under NDPR. Turning it off must stop the calls without needing a deploy.
     */
    @Test
    fun `disabled means no outbound call at all`() = runTest {
        assertThat(locator(enabled = false).locate("41.58.120.9")).isEqualTo(GeoLocation.UNKNOWN)
        assertThat(cache.loads).isZero()
    }

    /**
     * The property everything else rests on. The base URL here points nowhere, so the lookup fails
     * exactly as it would against a provider that is down, throttling, or has moved.
     */
    @Test
    fun `an unreachable provider yields an unknown location rather than an error`() = runTest {
        val result = locator().locate("41.58.120.9")

        assertThat(result).isEqualTo(GeoLocation.UNKNOWN)
    }
}

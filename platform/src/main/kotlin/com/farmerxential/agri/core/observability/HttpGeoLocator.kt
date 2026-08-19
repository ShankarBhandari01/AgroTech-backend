package com.farmerxential.agri.core.observability

import com.farmerxential.agri.contracts.observability.GeoLocation
import com.farmerxential.agri.contracts.observability.GeoLocator
import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.getOrLoad
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.github.resilience4j.kotlin.circuitbreaker.executeSuspendFunction
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import io.github.resilience4j.kotlin.timelimiter.executeSuspendFunction
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.awaitBody
import java.time.Duration

/**
 * Approximate location for an address, from an HTTP provider.
 *
 * ## Why this cannot be on the request path, and is not
 *
 * It is a network call to a third party, made while writing an audit row. Audit writes are already
 * fire-and-forget — subscribed independently once the response has completed — so nothing a user
 * waits on is behind this. That property is the whole reason a remote lookup is acceptable here at
 * all, and it must not be undone by moving the call earlier.
 *
 * ## Why the cache is load-bearing rather than an optimisation
 *
 * Lookups are keyed by address, and the number of distinct addresses a tenant produces in a month
 * is tens to low hundreds — not one per request. Cached, the provider sees roughly one call per new
 * address; uncached, it would see one per audited action and the free tier would be exhausted in
 * days. The TTL is long because an address's location does not meaningfully move.
 *
 * ## Why the breaker is programmatic
 *
 * Resilience4j resolves an annotation's `fallbackMethod` by appending `Throwable` to the *compiled*
 * parameter list, and a suspend function's compiled list already ends in `Continuation` — so the
 * fallback can never match, and the failure surfaces as a stack trace that looks like a Netty
 * fault. Three call sites in this codebase have that bug open. This one takes the programmatic form
 * instead, where the suspend function is passed explicitly and no signature matching is involved.
 *
 * ## What it does when it cannot answer
 *
 * Returns [GeoLocation.UNKNOWN]. Never throws, never propagates. A row that records who did what,
 * from which address, without a city name, is still evidence; a row that was never written because
 * a third party was down is not. Geolocation is the least important column on the row and must
 * behave like it.
 */
@Component
class HttpGeoLocator(
    webClientBuilder: WebClient.Builder,
    private val cache: CacheService,
    private val circuitBreakerRegistry: CircuitBreakerRegistry,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    @Value("\${app.observability.geo.url:http://ip-api.com/json}") private val baseUrl: String,
    @Value("\${app.observability.geo.enabled:true}") private val enabled: Boolean,
    @Value("\${app.cache.ttl.geolocation:30d}") private val ttl: Duration,
) : GeoLocator {

    private val logger = LoggerFactory.getLogger(HttpGeoLocator::class.java)

    private val webClient: WebClient by lazy { webClientBuilder.baseUrl(baseUrl).build() }

    override suspend fun locate(ipAddress: String?): GeoLocation {
        if (!enabled) return GeoLocation.UNKNOWN
        val address = ipAddress?.trim()?.takeIf { it.isNotBlank() } ?: return GeoLocation.UNKNOWN
        // Nothing to learn from a loopback or private address, and asking wastes a lookup against a
        // quota. This is also what a request that never traversed the proxy looks like.
        if (address.isNotRoutable()) return GeoLocation.UNKNOWN

        return runCatching {
            cache.getOrLoad(CACHE_NAME, address, ttl) { fetch(address) }
        }.getOrElse {
            logger.debug("Geolocation unavailable for {}: {}", address, it.message)
            GeoLocation.UNKNOWN
        }
    }

    private suspend fun fetch(address: String): GeoLocation =
        circuitBreakerRegistry.circuitBreaker(INSTANCE).executeSuspendFunction {
            timeLimiterRegistry.timeLimiter(INSTANCE).executeSuspendFunction {
                val response = webClient.get()
                    .uri("/{address}?fields=status,country,regionName,city", address)
                    .retrieve()
                    .awaitBody<IpApiResponse>()

                // The provider answers 200 with a body saying "fail" for an address it cannot place.
                if (!response.status.equals("success", ignoreCase = true)) GeoLocation.UNKNOWN
                else GeoLocation(
                    country = response.country?.take(MAX_FIELD),
                    region = response.regionName?.take(MAX_FIELD),
                    city = response.city?.take(MAX_FIELD),
                )
            }
        }

    /**
     * Loopback, link-local and RFC1918 space. Deliberately a prefix check rather than full address
     * parsing: this only needs to answer "is it worth asking about", and being wrong costs one
     * wasted lookup rather than a wrong answer.
     */
    private fun String.isNotRoutable(): Boolean =
        this == "127.0.0.1" || this == "::1" || this == "localhost" ||
            startsWith("10.") || startsWith("192.168.") || startsWith("169.254.") ||
            startsWith("172.16.") || startsWith("172.17.") || startsWith("172.18.") ||
            startsWith("172.19.") || startsWith("172.2") || startsWith("172.30.") ||
            startsWith("172.31.") || startsWith("fc") || startsWith("fd")

    private data class IpApiResponse(
        val status: String? = null,
        val country: String? = null,
        val regionName: String? = null,
        val city: String? = null,
    )

    private companion object {
        const val CACHE_NAME = "geolocation"

        /** Shares the resilience4j `default` config; see application.yml. */
        const val INSTANCE = "geo-api"

        /** Matches the column widths in V42 — a provider returning something long must not fail the insert. */
        const val MAX_FIELD = 80
    }
}

package com.farmerxential.agri.core.filter

import com.farmerxential.agri.core.http.ClientIpResolver
import com.farmerxential.agri.shared.constants.HttpConstants
import org.redisson.api.RateType
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import java.time.Duration

/**
 * Redis-backed (Redisson's reactive RRateLimiter), not resilience4j's in-memory limiter — this
 * app's existing shared coordination state (sessions, the prediction queue) is already
 * Redis-based, and an in-memory limiter would silently stop enforcing correctly the moment there
 * is more than one app instance behind a load balancer.
 *
 * Public auth routes (no identity to key on, and exactly what credential-stuffing/registration
 * spam bots target) get a tight, IP-keyed budget. Everything else is keyed by the authenticated
 * user id, falling back to IP if the request carries no valid token. This filter is a plain
 * WebFilter bean, which WebFlux applies at its default (lowest-precedence) order — Spring
 * Security's own filter chain registers at a very early, negative-Ordered precedence, so by the
 * time this filter runs, ReactiveSecurityContextHolder is already populated for the request.
 */
@Component
class RateLimitingWebFilter(
    redissonClient: RedissonClient,
    @Value("\${app.rate-limit.auth.limit:10}") private val authLimit: Long,
    @Value("\${app.rate-limit.auth.window-seconds:60}") private val authWindowSeconds: Long,
    @Value("\${app.rate-limit.default.limit:100}") private val defaultLimit: Long,
    @Value("\${app.rate-limit.default.window-seconds:60}") private val defaultWindowSeconds: Long,
    @Value("\${app.rate-limit.tile.limit:1200}") private val tileLimit: Long,
    @Value("\${app.rate-limit.tile.window-seconds:60}") private val tileWindowSeconds: Long
) : WebFilter {
    private val reactiveClient = redissonClient.reactive()

    private enum class Bucket(val id: String) { AUTH("auth"), TILE("tile"), REQ("req") }

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val path = exchange.request.path.value()
        // Keyed on the socket peer, every caller shared ONE bucket, because every request
        // arrives from the same proxy hop — so the 10-per-minute budget on login/register/refresh
        // was the whole platform's, and ten attempts by anybody locked out everybody.
        val clientIp = ClientIpResolver.resolve(exchange.request) ?: "unknown"

        // Map tiles have a fundamentally different rate profile: a single globe viewport fires
        // 100+ independent tile GETs in a burst. They must NOT share the general API budget, or one
        // pan exhausts it and every subsequent tile 429s (and a 429'd tile never renders, so it
        // never populates the Postgres cache — the storm never resolves). Tiles get their own high
        // ceiling here purely as abuse protection; real cost control is the per-user token bucket in
        // SentinelTileRateLimiter plus the tile cache.
        val bucket = when {
            AUTH_PATHS.any { path.endsWith(it) } -> Bucket.AUTH
            path.contains(TILE_PATH_MARKER) -> Bucket.TILE
            else -> Bucket.REQ
        }
        val limit = when (bucket) {
            Bucket.AUTH -> authLimit
            Bucket.TILE -> tileLimit
            Bucket.REQ -> defaultLimit
        }
        val windowSeconds = when (bucket) {
            Bucket.AUTH -> authWindowSeconds
            Bucket.TILE -> tileWindowSeconds
            Bucket.REQ -> defaultWindowSeconds
        }

        val keyMono = if (bucket == Bucket.AUTH) {
            Mono.just(clientIp)
        } else {
            ReactiveSecurityContextHolder.getContext()
                // mapNotNull, not map: Spring Security 7 types both the authentication and the
                // token's subject as nullable, and a Mono cannot carry null. Dropping the element
                // instead falls through to the switchIfEmpty below — an unauthenticated caller and
                // one whose token has no subject are both rate-limited by IP, as before.
                .mapNotNull { it.authentication }
                .filter { it is JwtAuthenticationToken && it.isAuthenticated }
                .mapNotNull { (it as JwtAuthenticationToken).token.subject }
                .switchIfEmpty(Mono.just(clientIp))
        }

        return keyMono.flatMap { key ->
            val limiter = reactiveClient.getRateLimiter("rate-limit:${bucket.id}:$key")
            limiter.trySetRate(RateType.OVERALL, limit, Duration.ofSeconds(windowSeconds))
                .then(limiter.tryAcquire())
                .flatMap { acquired ->
                    if (acquired) {
                        chain.filter(exchange)
                    } else {
                        exchange.response.statusCode = HttpStatus.TOO_MANY_REQUESTS
                        exchange.response.headers.add(HttpConstants.RETRY_AFTER_HEADER, windowSeconds.toString())
                        exchange.response.setComplete()
                    }
                }
        }
    }

    companion object {
        // tenant-signup is public AND creates rows, so it gets the tight IP-keyed budget rather
        // than the general one — an unthrottled org-creation endpoint is a spam vector.
        private val AUTH_PATHS = setOf("/auth/login", "/auth/tenant-signup", "/auth/activate", "/auth/refresh")
        private const val TILE_PATH_MARKER = "/gis/sentinel/tiles/"
    }
}

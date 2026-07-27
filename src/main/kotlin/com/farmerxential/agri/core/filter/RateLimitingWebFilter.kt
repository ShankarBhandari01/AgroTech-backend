package com.farmerxential.agri.core.filter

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
    @Value("\${app.rate-limit.default.window-seconds:60}") private val defaultWindowSeconds: Long
) : WebFilter {
    private val reactiveClient = redissonClient.reactive()

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val path = exchange.request.path.value()
        val clientIp = exchange.request.remoteAddress?.address?.hostAddress ?: "unknown"
        val isAuthPath = AUTH_PATHS.any { path.endsWith(it) }
        val limit = if (isAuthPath) authLimit else defaultLimit
        val windowSeconds = if (isAuthPath) authWindowSeconds else defaultWindowSeconds

        val keyMono = if (isAuthPath) {
            Mono.just(clientIp)
        } else {
            ReactiveSecurityContextHolder.getContext()
                .map { it.authentication }
                .filter { it is JwtAuthenticationToken && it.isAuthenticated }
                .map { (it as JwtAuthenticationToken).token.subject }
                .switchIfEmpty(Mono.just(clientIp))
        }

        return keyMono.flatMap { key ->
            val bucket = if (isAuthPath) "auth" else "req"
            val limiter = reactiveClient.getRateLimiter("rate-limit:$bucket:$key")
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
        private val AUTH_PATHS = setOf("/auth/login", "/auth/register", "/auth/refresh")
    }
}

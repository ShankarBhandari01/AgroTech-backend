package com.farmerxential.agri.core.config

import com.farmerxential.agri.core.security.JwtRequestExtractor
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono

/**
 * Spring's default bearer-token converter only reads the Authorization header. This app also
 * accepts the token from the httpOnly accessToken cookie (set at login), so extraction is
 * delegated to the same JwtRequestExtractor logic used everywhere else the raw token is needed,
 * then wrapped as a BearerTokenAuthenticationToken exactly like the default converter would.
 *
 * Public auth endpoints are skipped entirely here — not just left unauthenticated. Without this,
 * a client that happens to send a stale/expired/garbage Authorization header on a request to
 * e.g. /auth/login (common with tools like Postman that inherit an auth header at the collection
 * level) gets the *whole request* rejected with 401 "invalid_token" by the resource-server layer,
 * before it ever reaches the controller — even though /auth/login itself needs no authentication
 * at all. These routes never need the caller's identity, so any presented token is simply ignored.
 *
 * The notifications WebSocket is header-less at the Authorization level (the native browser
 * WebSocket API can't set an Authorization header), so it carries the token in the ONE header the
 * browser WS API does let you set: `Sec-WebSocket-Protocol`. The client connects with two
 * subprotocol values — a literal marker `access_token` followed by the JWT — and this reader picks
 * the JWT out of that header. This keeps the credential in a request header, never in the URL
 * (URLs end up in access logs / browser history / referrers, headers don't). A legacy
 * `?access_token=` query fallback is still accepted for these paths for backward compatibility and
 * for the Sentinel tile route (Cesium can fetch tiles as plain image URLs, which can't set the
 * subprotocol header) — every other route requires the Authorization header/cookie.
 */
@Component
class CookieOrHeaderBearerTokenResolver : ServerAuthenticationConverter {
    override fun convert(exchange: ServerWebExchange): Mono<Authentication> {
        val path = exchange.request.path.value()
        if (PUBLIC_AUTH_PATHS.any { path.endsWith(it) }) {
            return Mono.empty()
        }

        // "/ws/notifications", NOT "/notifications". This predicate is what allows ?access_token=
        // in the URL, and it was written when the socket lived on the bare name. When the socket
        // moved, leaving it here would have handed the REST inbox collection a query-token path —
        // so GET /api/v1/notifications?access_token=<JWT> would authenticate, putting a live token
        // into access logs, browser history and Referer headers. It follows the socket.
        val isWebSocketPath = path.isEmpty() || path == "/" || path.endsWith("/ws/notifications")
        // /files/ joins the tile route for the same reason: an <img src> cannot set an Authorization
        // header, and the access cookie is SameSite=Lax so it is not sent cross-origin from the
        // frontend's domain to this API. Without this every uploaded photo renders as a broken
        // image the moment its local blob preview is gone.
        val isQueryTokenPath = isWebSocketPath ||
            path.contains("/gis/sentinel/tiles/") ||
            path.contains("/files/")

        val token = JwtRequestExtractor.extractToken(exchange)
            ?: (if (isWebSocketPath) extractWebSocketProtocolToken(exchange) else null)
            ?: (if (isQueryTokenPath) exchange.request.queryParams.getFirst("access_token") else null)

        return Mono.justOrEmpty(token).map { BearerTokenAuthenticationToken(it) }
    }

    // The browser sends `new WebSocket(url, ["access_token", <jwt>])` as the request header
    // `Sec-WebSocket-Protocol: access_token, <jwt>`. Pull the JWT (the value after the marker) out.
    private fun extractWebSocketProtocolToken(exchange: ServerWebExchange): String? {
        val header = exchange.request.headers.getFirst("Sec-WebSocket-Protocol") ?: return null
        val parts = header.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val markerIndex = parts.indexOf(WS_TOKEN_MARKER)
        return if (markerIndex >= 0 && markerIndex + 1 < parts.size) parts[markerIndex + 1] else null
    }

    companion object {
        private val PUBLIC_AUTH_PATHS = setOf("/auth/login", "/auth/tenant-signup", "/auth/activate", "/auth/refresh", "/auth/logout")
        private const val WS_TOKEN_MARKER = "access_token"
    }
}

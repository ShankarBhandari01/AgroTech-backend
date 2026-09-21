package com.farmerxential.agri.core.http

import org.springframework.http.server.reactive.ServerHttpRequest

/**
 * The address the request actually came from, rather than the address it last hopped through.
 *
 * `request.remoteAddress` is the socket peer, and every request reaches this application through
 * Vercel and then nginx — so the peer is always the local hop. That is why the activity log reads
 * `127.0.0.1` for every row, sign-in history reads `Unknown IP`, and, less visibly, why
 * `RateLimitingWebFilter` puts every caller in one bucket: keyed on the proxy's address, the
 * per-IP budget for login, register and refresh is shared by the entire platform, so ten attempts
 * by anyone locks out everyone.
 *
 * `forward-headers-strategy: framework` does not fix this. It adapts the request URI from
 * `X-Forwarded-*`; it does not populate `remoteAddress`. Production runs with it set and still
 * logs the local hop.
 *
 * ## Which entry of X-Forwarded-For
 *
 * The header accumulates left to right, so the chain arriving here reads
 * `<client>, <vercel egress>` — nginx appends its own peer via `$proxy_add_x_forwarded_for`. The
 * leftmost entry is the client.
 *
 * Leftmost is only trustworthy because the Next.js proxy strips whatever the caller sent and
 * re-sets the header from Vercel's own value, which Vercel derives from the TCP connection. Before
 * that, a caller could prepend anything they liked and have it recorded as their address — which
 * matters more for the rate limiter than the log, since rotating a fake value per request would
 * evade the limit entirely.
 *
 * **Residual risk, deliberately accepted:** the backend is also reachable directly at its own
 * origin, bypassing Vercel, and a caller who does that can set this header freely. Closing it means
 * restricting the origin to the proxy at the network layer, which is a firewall change rather than
 * an application one. Recorded here so it is a known limitation rather than an assumption.
 */
object ClientIpResolver {

    private const val FORWARDED_FOR = "X-Forwarded-For"
    private const val REAL_IP = "X-Real-IP"

    /**
     * Returns the client address, or null when none can be determined — callers decide what to
     * store for an unknown, since a log row and a rate-limit key want different things.
     */
    fun resolve(request: ServerHttpRequest): String? =
        forwardedFor(request)
            // Set by nginx to ITS peer, so this is the proxy's address, not the client's. Still a
            // better answer than the loopback socket, and it is what remains when the chain is
            // absent — a direct call to the origin, or a health probe.
            ?: request.headers.getFirst(REAL_IP)?.trim()?.takeIf { it.isValidIp() }
            ?: request.remoteAddress?.address?.hostAddress

    private fun forwardedFor(request: ServerHttpRequest): String? =
        request.headers.getFirst(FORWARDED_FOR)
            ?.split(',')
            ?.map { it.trim() }
            ?.firstOrNull { it.isValidIp() }

    /**
     * Rejects anything that is not plausibly an address before it reaches a log row or a
     * rate-limit key. The header is caller-influenced at the edge, and an unbounded string used as
     * a Redis key is a way to fill Redis with keys of someone else's choosing.
     */
    private fun String.isValidIp(): Boolean {
        if (isBlank() || length > MAX_IP_LENGTH) return false
        // An IPv6 entry may be bracketed, and may carry a port; a v4 entry may carry one too.
        val bare = removePrefix("[").substringBefore(']').substringBefore('%')
        val withoutPort = if (bare.count { it == ':' } == 1) bare.substringBefore(':') else bare
        return withoutPort.isNotBlank() && withoutPort.all { it.isDigit() || it == '.' || it == ':' || it in 'a'..'f' || it in 'A'..'F' }
    }

    /** Longer than any valid address, including a bracketed IPv6 with a zone and a port. */
    private const val MAX_IP_LENGTH = 64
}

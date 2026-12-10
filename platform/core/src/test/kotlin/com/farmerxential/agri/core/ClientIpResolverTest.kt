package com.farmerxential.agri.core

import com.farmerxential.agri.core.http.ClientIpResolver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import java.net.InetSocketAddress

/**
 * The address every audit row and every rate-limit key is built from.
 *
 * Worth testing beyond the happy path because both consumers fail quietly when this is wrong.
 * A log full of `127.0.0.1` looks like data rather than a defect, and a rate limiter keyed on a
 * constant still returns 200s — it just stops limiting per caller and starts limiting everybody
 * together, which nobody notices until a user reports being locked out by somebody else's login
 * attempts.
 */
class ClientIpResolverTest {

    private fun request(
        forwardedFor: String? = null,
        realIp: String? = null,
        peer: String? = "127.0.0.1",
    ) = MockServerHttpRequest.get("/api/v1/farmers")
        .apply {
            forwardedFor?.let { header("X-Forwarded-For", it) }
            realIp?.let { header("X-Real-IP", it) }
            peer?.let { remoteAddress(InetSocketAddress(it, 54321)) }
        }
        .build()

    @Test
    fun `takes the client from the front of the forwarded chain`() {
        // What actually arrives in production: the caller, then the address nginx appended for the
        // hop it received the request from.
        val resolved = ClientIpResolver.resolve(request(forwardedFor = "41.58.120.9, 76.76.21.21"))

        assertThat(resolved).isEqualTo("41.58.120.9")
    }

    @Test
    fun `handles a single-entry chain`() {
        assertThat(ClientIpResolver.resolve(request(forwardedFor = "41.58.120.9")))
            .isEqualTo("41.58.120.9")
    }

    @Test
    fun `tolerates the spacing the header is written with`() {
        assertAll(
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "41.58.120.9,76.76.21.21"))).isEqualTo("41.58.120.9") },
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "  41.58.120.9 , 76.76.21.21 "))).isEqualTo("41.58.120.9") },
        )
    }

    @Test
    fun `falls back to X-Real-IP when there is no chain`() {
        // nginx sets this to its own peer, so it is the proxy rather than the client — still a
        // better answer than the loopback socket, and what remains for a direct call to the origin.
        assertThat(ClientIpResolver.resolve(request(realIp = "76.76.21.21")))
            .isEqualTo("76.76.21.21")
    }

    @Test
    fun `falls back to the socket when no headers are present`() {
        assertThat(ClientIpResolver.resolve(request(peer = "10.0.0.4")))
            .isEqualTo("10.0.0.4")
    }

    @Test
    fun `prefers the chain over both fallbacks`() {
        val resolved = ClientIpResolver.resolve(
            request(forwardedFor = "41.58.120.9", realIp = "76.76.21.21", peer = "127.0.0.1"),
        )

        assertThat(resolved).isEqualTo("41.58.120.9")
    }

    @Test
    fun `returns null when nothing identifies the caller`() {
        assertThat(ClientIpResolver.resolve(request(peer = null))).isNull()
    }

    /**
     * The header is caller-influenced at the edge, so what it contains is not automatically an
     * address. Neither consumer should ever see a value like this: it would be written into the
     * audit trail as though it were evidence, and used verbatim as a Redis key by the rate limiter,
     * which is a way to fill Redis with keys of somebody else's choosing.
     */
    @Test
    fun `rejects entries that are not addresses`() {
        assertAll(
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "not-an-ip", peer = "10.0.0.4"))).isEqualTo("10.0.0.4") },
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "<script>alert(1)</script>", peer = "10.0.0.4"))).isEqualTo("10.0.0.4") },
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "  ", peer = "10.0.0.4"))).isEqualTo("10.0.0.4") },
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "a".repeat(500), peer = "10.0.0.4"))).isEqualTo("10.0.0.4") },
        )
    }

    @Test
    fun `skips a junk first entry rather than discarding the whole chain`() {
        assertThat(ClientIpResolver.resolve(request(forwardedFor = "unknown, 41.58.120.9")))
            .isEqualTo("41.58.120.9")
    }

    @Test
    fun `resolves IPv6, bracketed or bare`() {
        assertAll(
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "2001:db8::1"))).isEqualTo("2001:db8::1") },
            { assertThat(ClientIpResolver.resolve(request(forwardedFor = "[2001:db8::1]:443"))).isEqualTo("[2001:db8::1]:443") },
        )
    }

    /**
     * The regression test for the bug being fixed. Two callers behind the same proxy must not
     * resolve to the same address, because that is precisely what made the per-IP rate limit into
     * one bucket for the whole platform.
     */
    @Test
    fun `two callers behind one proxy resolve to different addresses`() {
        val first = ClientIpResolver.resolve(request(forwardedFor = "41.58.120.9, 76.76.21.21"))
        val second = ClientIpResolver.resolve(request(forwardedFor = "197.210.60.4, 76.76.21.21"))

        assertThat(first).isNotEqualTo(second)
    }
}

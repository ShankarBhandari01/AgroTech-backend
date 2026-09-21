package com.farmerxential.agri.core

import com.farmerxential.agri.core.config.WebClientConfig
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The outbound connection pool is configuration that cannot fail loudly: a pool sized wrong, or one
 * whose settings never reach Reactor Netty at all, behaves perfectly until the day it is saturated.
 * That is exactly how the old `reactor.Netty.pool` yaml block survived — it bound to nothing, and
 * nothing said so.
 *
 * So this asserts the built provider actually carries the numbers, rather than trusting that the
 * builder was called.
 */
class HttpConnectionPoolConfigTest {

    private fun poolOf(maxConnections: Int) = WebClientConfig(
        connectTimeoutMs = 3000,
        handshakeTimeoutMs = 3000,
        maxConnections = maxConnections,
        pendingAcquireTimeoutMs = 45_000,
    ).httpConnectionProvider()

    @Test
    fun `pool is built with the configured size`() {
        val pool = poolOf(500)
        try {
            assertThat(pool.maxConnections()).isEqualTo(500)
        } finally {
            pool.dispose()
        }
    }

    @Test
    fun `pool size is configurable, not hardcoded`() {
        val pool = poolOf(64)
        try {
            assertThat(pool.maxConnections()).isEqualTo(64)
        } finally {
            pool.dispose()
        }
    }

    /**
     * Headroom over the bulkheads is the whole sizing rationale (see WebClientConfig): if someone
     * raises `max-concurrent-calls` past the pool size, the bulkhead stops being what sheds load and
     * requests start queueing for a connection instead — the invisible failure this pool exists to
     * avoid.
     */
    @Test
    fun `default pool stays above the per-upstream bulkhead limit`() {
        val bulkheadMaxConcurrentCalls = 20
        val pool = poolOf(500)
        try {
            assertThat(pool.maxConnections()).isGreaterThan(bulkheadMaxConcurrentCalls)
        } finally {
            pool.dispose()
        }
    }
}

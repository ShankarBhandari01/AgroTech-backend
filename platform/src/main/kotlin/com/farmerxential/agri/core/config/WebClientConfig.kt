package com.farmerxential.agri.core.config

import io.netty.channel.ChannelOption
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import reactor.netty.http.Http11SslContextSpec
import reactor.netty.http.client.HttpClient
import reactor.netty.resources.ConnectionProvider
import java.time.Duration

/**
 * Fail-fast connection timeouts for every autoconfigured [org.springframework.web.reactive.function.client.WebClient].
 *
 * A [WebClientCustomizer] bean is applied by Spring Boot to the shared `WebClient.Builder`, so all
 * outbound clients (weather, Sentinel, ML, earth-observation) inherit these without per-client wiring.
 *
 * Scope is deliberately limited to **connect** and **TLS-handshake** timeouts: both should always be
 * fast regardless of endpoint, and the default 10s handshake timeout is what produced the
 * `SslHandshakeTimeoutException` / 10s hangs against a flaky upstream. Response/read deadlines are NOT
 * set globally — those stay per-call with the resilience4j time-limiters, because some endpoints
 * (e.g. the FastAPI ML service) legitimately need long response times (30s) that a global cap
 * would break.
 */
@Configuration
class WebClientConfig(
    @Value("\${app.http-client.connect-timeout-ms:3000}") private val connectTimeoutMs: Int,
    @Value("\${app.http-client.handshake-timeout-ms:3000}") private val handshakeTimeoutMs: Long,
    @Value("\${app.http-client.max-connections:500}") private val maxConnections: Int,
    @Value("\${app.http-client.pending-acquire-timeout-ms:45000}") private val pendingAcquireTimeoutMs: Long,
) {
    /**
     * The outbound connection pool, shared by every WebClient in the application.
     *
     * `HttpClient.create()` with no argument uses Reactor Netty's global pool, whose size is
     * settable only through JVM system properties — which is why the `reactor.Netty.pool` block that
     * used to sit in application.yml did nothing at all: no Spring property maps onto it. Building
     * the provider here is what makes the number real, and makes it a bean so it can be asserted.
     *
     * ## What actually limits outbound concurrency
     *
     * [maxConnections] is **per remote host**, not global. It is not the binding constraint in this
     * application and is not meant to be: the resilience4j bulkheads cap each upstream at 20
     * concurrent calls, so no host can reach even a tenth of this. The pool is deliberately sized as
     * headroom, so that it is the bulkhead that sheds load — with a visible, per-upstream limit and
     * metrics — rather than requests queueing invisibly for a connection.
     *
     * Raise the bulkhead's `max-concurrent-calls` to admit more traffic to an upstream; this number
     * only needs to stay comfortably above it.
     */
    @Bean(destroyMethod = "dispose")
    fun httpConnectionProvider(): ConnectionProvider = ConnectionProvider.builder("agri-http")
        .maxConnections(maxConnections)
        // A caller blocked here is already doomed: every outbound call runs under a resilience4j
        // time limiter (5s, 30s for ML), which cancels the request — and with it the pending
        // acquisition — long before this fires. It is a backstop against unbounded queue growth,
        // not a deadline anyone waits out.
        .pendingAcquireTimeout(Duration.ofMillis(pendingAcquireTimeoutMs))
        // Reactor Netty never evicts idle connections by default. Upstreams close theirs after
        // their own idle period, and a pooled socket the far end has already closed surfaces as an
        // intermittent "connection reset by peer" on a request that did nothing wrong.
        .maxIdleTime(Duration.ofSeconds(30))
        .evictInBackground(Duration.ofSeconds(60))
        .build()

    @Bean
    fun httpClientTimeoutCustomizer(connectionProvider: ConnectionProvider): WebClientCustomizer =
        WebClientCustomizer { builder ->
            val httpClient = HttpClient.create(connectionProvider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                // forClient() keeps the default system trust store — cert verification is unchanged.
                .secure { spec ->
                    spec.sslContext(Http11SslContextSpec.forClient())
                        .handshakeTimeout(Duration.ofMillis(handshakeTimeoutMs))
                }
            builder.clientConnector(ReactorClientHttpConnector(httpClient))
        }
}

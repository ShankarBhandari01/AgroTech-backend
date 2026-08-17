package com.farmerxential.agri.core.config

import io.netty.channel.ChannelOption
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import reactor.netty.http.Http11SslContextSpec
import reactor.netty.http.client.HttpClient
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
) {
    @Bean
    fun httpClientTimeoutCustomizer(): WebClientCustomizer = WebClientCustomizer { builder ->
        val httpClient = HttpClient.create()
            .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
            // forClient() keeps the default system trust store — cert verification is unchanged.
            .secure { spec ->
                spec.sslContext(Http11SslContextSpec.forClient())
                    .handshakeTimeout(Duration.ofMillis(handshakeTimeoutMs))
            }
        builder.clientConnector(ReactorClientHttpConnector(httpClient))
    }
}

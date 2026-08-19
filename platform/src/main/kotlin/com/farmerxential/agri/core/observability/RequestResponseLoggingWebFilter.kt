package com.farmerxential.agri.core.observability

import com.farmerxential.agri.core.utils.SensitiveDataSanitizer
import org.slf4j.LoggerFactory
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.http.server.reactive.ServerHttpRequestDecorator
import org.springframework.http.server.reactive.ServerHttpResponseDecorator
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

/**
 * Logs every HTTP request/response body (redacted) so an engineer tailing the console can see
 * exactly what a caller sent and what the app answered, without needing a debugger attached.
 * Skipped for the WebSocket upgrade paths and actuator noise, and capped at MAX_LOGGED_BYTES so a
 * large file/report payload doesn't get buffered into a multi-megabyte log line.
 */
@Component
class RequestResponseLoggingWebFilter : WebFilter {
    private val logger = LoggerFactory.getLogger("com.farmerxential.agri.http")

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val path = exchange.request.path.value()
        if (SKIPPED_PATHS.any { path.contains(it) }) {
            return chain.filter(exchange)
        }

        val request = exchange.request
        val method = request.method.name()
        val headers = sanitizedHeaders(request.headers)

        // Multipart uploads: never buffer/re-wrap the body. Draining and re-emitting a multipart
        // stream corrupts boundary detection (the parser fails with "Could not find first boundary"),
        // and buffering a whole file into memory just to log it is wasteful. Log headers only and pass
        // the original body straight through to WebFlux's native multipart parser; still log the response.
        if (request.headers.contentType?.type.equals("multipart", ignoreCase = true)) {
            logger.info("[HTTP REQ] $method $path headers=$headers body=<multipart, not buffered>")
            val decoratedResponse = LoggingResponseDecorator(exchange.response, method, path)
            return chain.filter(exchange.mutate().response(decoratedResponse).build())
        }

        return DataBufferUtils.join(request.body)
            .defaultIfEmpty(exchange.response.bufferFactory().wrap(ByteArray(0)))
            .flatMap { buffer ->
                val bodyBytes = ByteArray(buffer.readableByteCount())
                buffer.read(bodyBytes)
                DataBufferUtils.release(buffer)

                logger.info(
                    "[HTTP REQ] $method $path headers=$headers body=${describeBody(bodyBytes)}"
                )

                val decoratedRequest = object : ServerHttpRequestDecorator(request) {
                    override fun getBody(): Flux<DataBuffer> =
                        if (bodyBytes.isEmpty()) Flux.empty()
                        else Flux.just(exchange.response.bufferFactory().wrap(bodyBytes))
                }

                val decoratedResponse = LoggingResponseDecorator(exchange.response, method, path)

                chain.filter(exchange.mutate().request(decoratedRequest).response(decoratedResponse).build())
            }
    }

    private inner class LoggingResponseDecorator(
        delegate: org.springframework.http.server.reactive.ServerHttpResponse,
        private val method: String,
        private val path: String
    ) : ServerHttpResponseDecorator(delegate) {

        override fun writeWith(body: org.reactivestreams.Publisher<out DataBuffer>): Mono<Void> {
            return DataBufferUtils.join(body)
                .defaultIfEmpty(bufferFactory().wrap(ByteArray(0)))
                .flatMap { buffer ->
                    val respBytes = ByteArray(buffer.readableByteCount())
                    buffer.read(respBytes)
                    DataBufferUtils.release(buffer)

                    val status = statusCode?.value() ?: 0
                    logger.info(
                        "[HTTP RES] $method $path -> $status body=${describeBody(respBytes)}"
                    )

                    super.writeWith(Mono.just(bufferFactory().wrap(respBytes)))
                }
        }
    }

    private fun sanitizedHeaders(headers: org.springframework.http.HttpHeaders): Map<String, String> =
        headers.toSingleValueMap().mapValues { (name, value) -> SensitiveDataSanitizer.sanitizeHeaderValue(name, value) }

    private fun describeBody(bytes: ByteArray): String {
        if (bytes.isEmpty()) return "-"
        if (bytes.size > MAX_LOGGED_BYTES) return "<${bytes.size} bytes, too large to log>"
        return SensitiveDataSanitizer.sanitizeJson(String(bytes, Charsets.UTF_8))
    }

    companion object {
        private const val MAX_LOGGED_BYTES = 8 * 1024
        // "/ws/notifications" is the socket, whose long-lived upgrade has nothing useful to log.
        // Matched with `contains`, the bare "/notifications" also swallowed every REST call to the
        // inbox collection — silently excluding a whole resource from request logging.
        private val SKIPPED_PATHS = setOf("/ws/notifications", "/actuator/health", "/actuator/prometheus")
    }
}

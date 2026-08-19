package com.farmerxential.agri.core.observability

import com.farmerxential.agri.core.utils.TraceIdSanitizer
import io.micrometer.context.ContextRegistry
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.Timer
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import reactor.util.context.Context
import java.util.concurrent.TimeUnit

/**
 * Computes/propagates the request's trace id and records the custom request-timer metric.
 *
 * The trace id used to only ever appear in this filter's own log line (appended manually to the
 * message string) — logback-spring.xml's %X{traceId} pattern, which is supposed to show it on
 * *every* log line from *every* logger, was always empty because nothing ever populated MDC.
 * A plain MDC.put() here wouldn't be enough on its own: WebFlux/Reactor hops between scheduler
 * threads as a request flows through suspend functions deeper in the call stack, and MDC is
 * thread-local, so anything set on this filter's thread is invisible once execution moves to a
 * different one. The fix is to write the trace id into Reactor's own Context (which *does*
 * survive thread hops) and register a ThreadLocalAccessor so Reactor's automatic context
 * propagation (built into reactor-core, active whenever io.micrometer:context-propagation is on
 * the classpath — already true here) copies it into MDC around every operator boundary.
 */
@Component
class TelemetryFilter(
    private val meterRegistry: MeterRegistry
) : WebFilter {
    private val logger = LoggerFactory.getLogger(TelemetryFilter::class.java)

    @PostConstruct
    fun registerTraceIdMdcAccessor() {
        ContextRegistry.getInstance().registerThreadLocalAccessor(
            TRACE_ID_KEY,
            { MDC.get(TRACE_ID_KEY) },
            { value: String -> MDC.put(TRACE_ID_KEY, value) },
            { MDC.remove(TRACE_ID_KEY) }
        )
    }

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val startTime = System.currentTimeMillis()
        val traceId = TraceIdSanitizer.sanitize(
            exchange.request.headers.getFirst("traceparent")
                ?: exchange.request.headers.getFirst("X-Correlation-ID")
        )

        exchange.response.headers.add("X-Trace-ID", traceId)
        val path = exchange.request.uri.path
        val method = exchange.request.method.name()

        return chain.filter(exchange)
            .doFinally {
                val durationMs = System.currentTimeMillis() - startTime
                val statusCode = exchange.response.statusCode?.value() ?: 500

                // Record Prometheus Timer Metric
                Timer.builder("http.server.requests.custom")
                    .tag("uri", path)
                    .tag("method", method)
                    .tag("status", statusCode.toString())
                    .register(meterRegistry)
                    .record(durationMs, TimeUnit.MILLISECONDS)

                logger.info("[TELEMETRY METRIC] $method $path -> HTTP $statusCode (${durationMs}ms)")
            }
            .contextWrite(Context.of(TRACE_ID_KEY, traceId))
    }

    companion object {
        const val TRACE_ID_KEY = "traceId"
    }
}

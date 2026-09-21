package com.farmerxential.agri.core.observability

import com.farmerxential.agri.core.utils.TraceIdSanitizer
import com.farmerxential.agri.shared.constants.HttpConstants
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono

/** Echoes a correlation id back on every response for request tracing across logs. */
@Component
class CorrelationIdWebFilter : WebFilter {
    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val correlationId = TraceIdSanitizer.sanitize(exchange.request.headers.getFirst(HttpConstants.CORRELATION_ID_HEADER))
        exchange.response.headers.add(HttpConstants.CORRELATION_ID_HEADER, correlationId)
        return chain.filter(exchange)
    }
}

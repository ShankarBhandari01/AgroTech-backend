package com.farmerxential.agri

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import reactor.core.publisher.Hooks

@SpringBootApplication
class AgriApplication

fun main(args: Array<String>) {
    // Spring Boot's own ReactorAutoConfiguration only calls this when
    // spring.reactor.context-propagation resolves to AUTO, which depends on defaults/conditions
    // that turned out NOT to be firing in this app (confirmed live: TelemetryFilter's MDC
    // ThreadLocalAccessor was registered correctly but never actually got restored across thread
    // hops without this). Calling it explicitly, before the context is even built, removes that
    // ambiguity — every reactive chain in the app benefits, not just the ones started after
    // Spring's own bean initialization order happens to enable it.
    Hooks.enableAutomaticContextPropagation()
    runApplication<AgriApplication>(*args)
}

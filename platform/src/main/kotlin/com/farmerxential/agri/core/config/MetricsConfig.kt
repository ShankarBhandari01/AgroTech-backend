package com.farmerxential.agri.core.config

import io.micrometer.core.instrument.config.MeterFilter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.util.function.Function

/**
 * Custom Micrometer configuration to prevent URI tag cardinality explosion.
 * Satellite map tile requests (/gis/sentinel/tiles/z/x/y.png) generate thousands of unique path
 * strings that would otherwise exhaust Spring Boot's max-uri-tags limit (default 100).
 * This filter collapses all tile requests into a single templated tag value:
 * `/gis/sentinel/tiles/{z}/{x}/{y}.png`.
 */
@Configuration
class MetricsConfig {

    @Bean
    fun tileUriMeterFilter(): MeterFilter {
        return MeterFilter.replaceTagValues("uri", Function<String, String> { uri ->
            if (uri.contains("/gis/sentinel/tiles/")) {
                "/gis/sentinel/tiles/{z}/{x}/{y}.png"
            } else {
                uri
            }
        })
    }
}

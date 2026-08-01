package com.farmerxential.agri.core.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Configuration
import java.time.Duration

/**
 * Dynamic, configurable TTL definitions for all Redis and system data caches.
 * Configured in application.yml under `app.cache.ttl` and overrideable via environment variables.
 */
@Configuration
@ConfigurationProperties(prefix = "app.cache.ttl")
class CacheProperties {
    var weather: Duration = Duration.ofMinutes(30)
    var userSession: Duration = Duration.ofHours(24)
    var refreshToken: Duration = Duration.ofDays(7)
    var gracePeriod: Duration = Duration.ofSeconds(30)
    var sentinelTile: Duration = Duration.ofHours(24)
}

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

    /**
     * Short on purpose: the dashboard shows operational figures people act on, so a stale alert
     * count is worse than a slow one. Long enough to absorb a page load, not long enough to show
     * anyone yesterday's numbers.
     */
    var dashboardOverview: Duration = Duration.ofMinutes(1)
    var userSession: Duration = Duration.ofHours(24)
    var refreshToken: Duration = Duration.ofDays(7)
    var gracePeriod: Duration = Duration.ofSeconds(30)

    /**
     * Unused. Sentinel tiles are cached in Postgres (`sentinel_tile_cache`, V8) keyed by
     * z/x/y/layer/date, not in Redis, and that table has no expiry — a rendered tile for a fixed
     * date never goes stale. Left declared rather than deleted because a Redis near-cache in front
     * of that table is a plausible next step and this is where its TTL would go.
     */
    var sentinelTile: Duration = Duration.ofHours(24)

    /**
     * Today's weather grid: one Open-Meteo call per region, twelve in the live response, all
     * sharing one circuit breaker. Easily the most expensive read on the dashboard, and the
     * underlying data updates hourly at best — a five-minute window costs nothing in accuracy.
     */
    var dashboardWeather: Duration = Duration.ofMinutes(5)

    /**
     * Report aggregates (summary, extension-worker directory). Historical roll-ups that nobody
     * watches for live movement, unlike the alert counts on the overview.
     */
    var dashboardReports: Duration = Duration.ofMinutes(5)

    /**
     * Interventions. Shorter than the other reports because this list is written to from the UI —
     * eviction on write is what actually keeps it correct (see InterventionServiceImpl), and this
     * is the backstop for the paths that write without a tenant in context.
     */
    var dashboardInterventions: Duration = Duration.ofMinutes(2)

    /**
     * Reference lists: regions, specialties, roles, permissions, platform modules. Read on nearly
     * every admin screen and written a handful of times a year, so the TTL is long — correctness
     * comes from eviction on write, which is exact here because each list is a single entry with no
     * pagination or filters to enumerate.
     */
    var referenceData: Duration = Duration.ofMinutes(30)

    /**
     * GET /auth/me, keyed per user.
     *
     * Short, and NOT evicted on write. More than a dozen paths change what this returns — role
     * assignment, permission grants and revokes, user and profile edits, status changes — and an
     * eviction net that misses one of them leaves somebody looking at permissions they no longer
     * have, with nothing to indicate it. A minute of staleness that always ends is easier to reason
     * about than complete-looking invalidation that has a hole in it.
     *
     * Nothing is enforced from this response: authorisation is checked server-side per request, so
     * the window affects what the UI offers, never what the API permits.
     */
    var currentUser: Duration = Duration.ofSeconds(60)
}

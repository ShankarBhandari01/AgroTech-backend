package com.farmerxential.agri.core.observability

import com.farmerxential.agri.contracts.observability.ObservationPolicy
import com.farmerxential.agri.contracts.observability.UserAgentInfo
import org.springframework.http.HttpMethod
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * The rules this deployment applies when deciding what to record about a request.
 *
 * All three answers live together because they are always asked together, by one caller, about one
 * request. Three separate types with one implementation each meant that reading the audit filter
 * required opening four files to learn three rules.
 *
 * Replaceable as a unit: an operator with a different audit obligation supplies another
 * ObservationPolicy bean and changes every rule coherently, rather than three beans that could
 * disagree with each other about what a route even is.
 */
@Component
class DefaultObservationPolicy : ObservationPolicy {


    // resourcePath() already strips /api/v1; entries here are the first meaningful segment of
    // what remains (after also dropping a leading "admin-dashboard").
    private val ENTITY_TYPES = mapOf(
        "farmers" to "farmer",
        "users" to "user",
        "interventions" to "intervention",
        "roles" to "role",
        "regions" to "region",
        "specialties" to "specialty",
        "tenants-manage" to "tenant",
        "tenants" to "tenant",
        "files" to "file"
    )

    override fun classify(method: HttpMethod, resourcePath: String): Pair<String, String> {
        val segments = resourcePath.trim('/').split('/').filter { it.isNotBlank() }
        val effective = if (segments.firstOrNull() == "admin-dashboard") segments.drop(1) else segments
        val entitySegment = effective.firstOrNull() ?: return method.name() to "unknown"
        val entityType = ENTITY_TYPES[entitySegment] ?: entitySegment

        // Route-specific verb wins over the method: the review outcome (approve/reject) is in the
        // body, which this filter never reads, so REVIEW is as specific as a pure route match gets.
        // Layer 2 (AuditRecorder, Task 3) refines it once the outcome is known.
        if (entitySegment == "farmers" && effective.lastOrNull() == "review") {
            return "REVIEW" to "farmer"
        }

        val actionType = when (method) {
            HttpMethod.POST -> "CREATE"
            HttpMethod.PUT, HttpMethod.PATCH -> "UPDATE"
            HttpMethod.DELETE -> "DELETE"
            // Only reads that ViewLogPolicy admitted reach here — one identified record, not a
            // list. Without this a view would be stamped with the literal method name, and the
            // action column would read "GET", which is the failure this whole classifier exists to
            // stop.
            HttpMethod.GET -> "VIEW"
            else -> method.name()
        }
        return actionType to entityType
    }



    /**
     * Paths that must never produce a row regardless of shape.
     *
     * `actuator` earns its place by arithmetic: the container health check hits it every fifteen
     * seconds and the uptime monitor every five minutes, which is over 5,000 rows a day recording
     * that the machine is still switched on.
     */
    private val NEVER_RECORDED = listOf("actuator", "audit-logs")

    /** True when [resourcePath] identifies a single record worth recording a read of. */
    override fun shouldRecordView(resourcePath: String): Boolean {
        val segments = resourcePath.trim('/').split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return false
        if (segments.first() in NEVER_RECORDED) return false

        // A trailing identifier is what distinguishes reading one record from listing many. A
        // sub-resource read (`farmers/<uuid>/farms`) is a collection under a record, not a record.
        return segments.last().isIdentifier()
    }

    /**
     * Ids in this application are UUIDs everywhere. Deliberately strict: a looser rule (any segment
     * that is not a known collection name) would classify a misspelled route as an entity read and
     * quietly fill the table with rows for a path that does not exist.
     */
    private fun String.isIdentifier(): Boolean =
        runCatching { UUID.fromString(this) }.isSuccess



    private val UNKNOWN = UserAgentInfo("unknown", "unknown", "unknown")

    private val BOT_MARKERS = listOf(
        "bot", "spider", "crawler", "crawl", "slurp", "facebookexternalhit",
        "curl/", "wget/", "python-requests", "postmanruntime", "headlesschrome"
    )

    override fun describeClient(userAgent: String?): UserAgentInfo {
        val ua = userAgent?.trim().orEmpty()
        if (ua.isBlank()) return UNKNOWN
        val lower = ua.lowercase()
        val isBot = BOT_MARKERS.any { lower.contains(it) }

        val deviceType = when {
            isBot -> "bot"
            lower.contains("ipad") || (lower.contains("android") && !lower.contains("mobile")) -> "tablet"
            lower.contains("iphone") || lower.contains("android") || lower.contains("mobile") -> "mobile"
            lower.contains("windows") || lower.contains("macintosh") || lower.contains("mac os x") ||
                lower.contains("linux") || lower.contains("x11") -> "desktop"
            else -> "unknown"
        }

        val osName = when {
            lower.contains("android") -> "Android"
            lower.contains("iphone") || lower.contains("ipad") -> "iOS"
            lower.contains("windows") -> "Windows"
            lower.contains("mac os x") || lower.contains("macintosh") -> "macOS"
            lower.contains("linux") -> "Linux"
            else -> "unknown"
        }

        val browserName = when {
            isBot -> "bot"
            lower.contains("edg/") -> "Edge"
            lower.contains("opr/") || lower.contains("opera") -> "Opera"
            lower.contains("crios") -> "Chrome"
            lower.contains("fxios") -> "Firefox"
            lower.contains("chrome") && !lower.contains("chromium") -> "Chrome"
            lower.contains("firefox") -> "Firefox"
            lower.contains("safari") && !lower.contains("chrome") -> "Safari"
            else -> "unknown"
        }

        return UserAgentInfo(deviceType, osName, browserName)
    }
}

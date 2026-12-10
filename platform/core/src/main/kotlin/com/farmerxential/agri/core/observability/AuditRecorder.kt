package com.farmerxential.agri.core.observability

import com.farmerxential.agri.contracts.observability.ActivityRecorder
import com.farmerxential.agri.contracts.observability.GeoLocator
import com.farmerxential.agri.contracts.observability.ObservationPolicy
import com.farmerxential.agri.core.http.ClientIpResolver
import org.springframework.http.HttpHeaders
import com.farmerxential.agri.core.security.CurrentUserContext
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.reactor.mono
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import kotlin.coroutines.coroutineContext
import java.util.UUID

private val DIFF_MAPPER = ObjectMapper()

/**
 * Compares [before] and [after] through the caller-supplied [fields] map (field name -> accessor)
 * and returns a JSON object of only the fields whose value changed, shaped
 * `{"field": {"from": ..., "to": ...}}`.
 *
 * Redaction happens INSIDE this function, not at the call site: [AuditRedaction.isDropped] fields
 * never enter the output no matter what a caller passes in [fields] — deny-by-default, so a field
 * named `passwordHash` cannot leak into an audit row because someone forgot to filter it out first.
 *
 * Accessors should already return a JSON-primitive value (String, Number, Boolean, UUID, or null).
 * This stays a small diff helper, not a general-purpose object serializer — a caller with an enum
 * or date field converts it first (`.wire`, `.toString()`, ...).
 */
fun <T> auditDiff(before: T, after: T, fields: Map<String, (T) -> Any?>): String {
    val changed = linkedMapOf<String, Any?>()
    for ((name, accessor) in fields) {
        if (AuditRedaction.isDropped(name)) continue
        val from = accessor(before)
        val to = accessor(after)
        if (from == to) continue
        changed[name] = linkedMapOf("from" to AuditRedaction.mask(name, from), "to" to AuditRedaction.mask(name, to))
    }
    return DIFF_MAPPER.writeValueAsString(changed)
}

/**
 * Layer 2 of the audit trail (see [com.farmerxential.agri.core.observability.AuditLogWebFilter]
 * for Layer 1): what a service calls once it knows the human label and the diff for a mutation it
 * just made — entity_label and changes are known only here, never at the filter.
 *
 * Marks the request's exchange so the filter skips writing its own generic row for the same
 * request — without that, a reviewed farmer would produce two rows for one action. The exchange is
 * read from the coroutine's Reactor context, where [com.farmerxential.agri.core.observability.AuditLogWebFilter]
 * puts it; marking is a synchronous, in-memory attribute set, so it is guaranteed to have happened
 * before the filter checks it once the response completes.
 *
 * The actual write is fire-and-forget, exactly like the filter's own: subscribed independently, so
 * a slow or failing audit insert can never slow down or fail the caller's request.
 */
@Component
class AuditRecorder(
    private val activityRecorder: ActivityRecorder,
    private val geoLocator: GeoLocator,
    private val observationPolicy: ObservationPolicy,
) {

    private val logger = LoggerFactory.getLogger(AuditRecorder::class.java)

    /**
     * Records one audit row for the current request and marks the exchange so
     * [com.farmerxential.agri.core.observability.AuditLogWebFilter] does not also write one.
     * A no-op when there is no authenticated user in context — no row without a tenant from a
     * signed token.
     */
    suspend fun recordChange(
        entityType: String,
        entityLabel: String,
        actionType: String,
        resourceId: String?,
        changes: String?
    ) {
        val user = CurrentUserContext.getOrNull() ?: return
        markHandled()

        mono {
            // Read from the exchange this recorder already reaches through the Reactor context.
            // These were null before, which meant the rows that matter most — an approval, a
            // rejection, a status change — were the only ones with no address, no device and no
            // location, while a routine list request had all three.
            val request = currentExchange()?.request
            val ipAddress = request?.let { ClientIpResolver.resolve(it) }
            val userAgent = request?.headers?.getFirst(HttpHeaders.USER_AGENT)
            val client = observationPolicy.describeClient(userAgent)
            val geo = geoLocator.locate(ipAddress)

            activityRecorder.record(
                tenantId = user.tenantId,
                userId = user.userId,
                action = actionType,
                resource = entityType,
                resourceId = resourceId,
                status = "SUCCESS",
                ipAddress = ipAddress,
                userAgent = userAgent,
                actionType = actionType,
                entityType = entityType,
                entityLabel = entityLabel.take(MAX_LABEL_LENGTH),
                changes = changes,
                deviceType = client.deviceType,
                osName = client.osName,
                browserName = client.browserName,
                geoCountry = geo.country,
                geoRegion = geo.region,
                geoCity = geo.city,
            )
        }.subscribe(
            {},
            { e -> logger.warn("Failed to record audit change for $entityType $resourceId: ${e.message}") }
        )
    }

    /**
     * Records a sign-in, sign-out or token refresh with the same enrichment every other row gets.
     *
     * These rows do not come through [AuditLogWebFilter] — it skips the auth routes deliberately,
     * because a login has no tenant to attribute until the credentials are checked. The auth
     * services therefore wrote their own rows, and wrote them bare: no action type, no device and
     * no location, on what turned out to be half of every row in the table. Sign-in history is
     * exactly where "which device, from where" is the question being asked, so it is the worst
     * place to have been missing it.
     *
     * Separate from [recordChange] rather than folded into it: there is no entity, no diff and no
     * CurrentUserContext yet (this runs while establishing who the user is), and no exchange to
     * mark — the three things recordChange exists to handle.
     */
    suspend fun recordAuthEvent(
        tenantId: String,
        userId: UUID?,
        actionType: String,
        resource: String,
        status: String,
        ipAddress: String?,
        userAgent: String?,
    ) {
        mono {
            val client = observationPolicy.describeClient(userAgent)
            val geo = geoLocator.locate(ipAddress)

            activityRecorder.record(
                tenantId = tenantId,
                userId = userId,
                action = actionType,
                resource = resource,
                resourceId = userId?.toString(),
                status = status,
                ipAddress = ipAddress,
                userAgent = userAgent,
                actionType = actionType,
                entityType = AUTH_ENTITY_TYPE,
                deviceType = client.deviceType,
                osName = client.osName,
                browserName = client.browserName,
                geoCountry = geo.country,
                geoRegion = geo.region,
                geoCity = geo.city,
            )
        }.subscribe(
            {},
            { e -> logger.warn("Failed to record $actionType for user $userId: ${e.message}") }
        )
    }

    private suspend fun markHandled() {
        currentExchange()?.attributes?.put(ActivityRecorder.HANDLED_ATTRIBUTE, true)
    }

    private suspend fun currentExchange(): ServerWebExchange? {
        val context = coroutineContext[ReactorContext]?.context ?: return null
        return if (context.hasKey(ActivityRecorder.EXCHANGE_CONTEXT_KEY)) context.get(ActivityRecorder.EXCHANGE_CONTEXT_KEY) else null
    }

    companion object {
        private const val MAX_LABEL_LENGTH = 200

        /** Entity type for sign-in/out and refresh rows, so the audit filter can select them. */
        const val AUTH_ENTITY_TYPE = "auth"
    }
}

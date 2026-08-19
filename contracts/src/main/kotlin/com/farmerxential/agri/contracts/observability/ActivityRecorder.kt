package com.farmerxential.agri.contracts.observability

import java.util.UUID

/**
 * How foundation code writes an activity row without knowing what stores it.
 *
 * The audit trail lives in a feature module — it owns a table, a repository, migrations and a
 * row-security policy. `AuditLogWebFilter` is the opposite: cross-cutting infrastructure that runs
 * for every request, belonging beside RateLimitingWebFilter and TelemetryFilter rather than inside
 * any one feature. Those two facts pull in opposite directions, and this port is what resolves it:
 * the filter depends on an interface here, the audit module implements it, and foundation code
 * never names a feature.
 *
 * The same shape the codebase already uses elsewhere — NotificationDispatcher reads through
 * UserDirectory and TenantDirectory rather than depending on the users module.
 *
 * Parameters are primitives on purpose. A richer request type would have to live here too, and
 * would then be a second definition of something the audit module already models.
 */
interface ActivityRecorder {

    /**
     * Writes one row. Implementations must be fire-and-forget from the caller's point of view: a
     * slow or failing audit insert can never delay or break the request that triggered it.
     *
     * [tenantId] is required and comes from a signed token, never a header — an audit trail an
     * outsider can write into is not evidence of anything.
     */
    suspend fun record(
        tenantId: String,
        userId: UUID?,
        action: String,
        resource: String,
        resourceId: String?,
        status: String,
        ipAddress: String?,
        userAgent: String?,
        actionType: String?,
        entityType: String?,
        entityLabel: String? = null,
        changes: String? = null,
        deviceType: String? = null,
        osName: String? = null,
        browserName: String? = null,
        geoCountry: String? = null,
        geoRegion: String? = null,
        geoCity: String? = null,
    )

    companion object {
        /**
         * Reactor context key carrying the live exchange, so a service deep inside a handler can
         * mark the request as already recorded without every signature growing an exchange
         * parameter.
         */
        const val EXCHANGE_CONTEXT_KEY = "agri.audit.exchange"

        /**
         * Exchange attribute set once a service has written its own, richer row. The filter checks
         * it and stays quiet — without that, one reviewed farmer produces two rows.
         */
        const val HANDLED_ATTRIBUTE = "agri.audit.handled"
    }
}

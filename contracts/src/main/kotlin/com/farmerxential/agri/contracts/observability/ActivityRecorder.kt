package com.farmerxential.agri.contracts.observability

import java.util.UUID

/**
 * How foundation code writes an activity row without knowing what stores it: the audit filter is
 * cross-cutting infrastructure, the audit trail is a feature that owns a table, and this is the
 * seam between them.
 *
 * Parameters are primitives so the request type stays the audit module's alone.
 */
interface ActivityRecorder {

    /**
     * Writes one row, fire-and-forget: a slow audit insert must never delay the request.
     *
     * [tenantId] comes from a signed token, never a header — a trail an outsider can write into is
     * not evidence of anything.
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
        /** Reactor context key for the live exchange, so a deep service can mark it recorded. */
        const val EXCHANGE_CONTEXT_KEY = "agri.audit.exchange"

        /** Set once a service wrote its own richer row; the filter then stays quiet. */
        const val HANDLED_ATTRIBUTE = "agri.audit.handled"
    }
}

package com.farmerxential.agri.contracts.notification

import java.util.UUID

/**
 * One inbox row, already addressed to one person.
 *
 * The fan-out has happened by the time an entry exists: the dispatcher resolved the audience and
 * produced one of these per recipient. Nothing downstream needs to know an audience was involved.
 *
 * Lives in `contracts` because the foundation writes these and a feature module stores them, and
 * neither may depend on the other — the foundation must not name a feature (architecture rule 1),
 * and the foundation must not own a table (rule 7).
 */
data class InboxEntry(
    val tenantId: UUID,
    val userId: UUID,
    val eventType: String,
    val severity: InboxSeverity,
    val title: String,
    val body: String,
    /** Where clicking it goes, e.g. `/dashboard/farmers?id=...`. Null when there is nowhere useful. */
    val link: String? = null,
    val payload: Map<String, Any?> = emptyMap(),
    /** Unique per user. A redispatch of the same logical event must not produce a second row. */
    val dedupeKey: String
)

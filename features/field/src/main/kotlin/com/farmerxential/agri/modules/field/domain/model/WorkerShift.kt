package com.farmerxential.agri.modules.field.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * A worker's tracked shift. The row additionally carries point counts, distance and audit
 * timestamps, none of which the domain reads.
 */
data class WorkerShift(
    val shiftId: UUID,
    val tenantId: UUID,
    val userId: UUID,
    val startedAt: OffsetDateTime,
    val endedAt: OffsetDateTime? = null,
    /** Fixes recorded against this shift; surfaced in the shift response. */
    val pointCount: Int = 0,
)

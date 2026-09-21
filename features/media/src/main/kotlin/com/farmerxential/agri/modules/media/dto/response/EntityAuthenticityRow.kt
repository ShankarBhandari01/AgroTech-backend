package com.farmerxential.agri.modules.media.dto.response

import java.util.UUID

/**
 * Raw projection for "the worst photo verdict per entity".
 *
 * `reasons` is JSON text because the query casts the JSONB column with `::text` — the same thing
 * RankedFarmerRow does with its aggregated farms, and for the same reason: R2DBC hands JSON back as
 * a String, never as a typed list, so the parse belongs to the adapter above this.
 */
data class EntityAuthenticityRow(
    val entityId: UUID,
    val authenticity: String,
    val reasons: String?
)

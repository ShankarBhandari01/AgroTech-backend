package com.farmerxential.agri.modules.users.farms.domain.model

import java.time.LocalDateTime
import java.util.UUID

/**
 * Plain business model for a single farm plot. A farmer owns zero-or-more of these (1:N with
 * farmer_profiles). [crops]/[farmCoordinates] are raw JSON text — the R2DBC-specific
 * [io.r2dbc.postgresql.codec.Json] wrapper stays in the data layer, mirroring how
 * [com.farmerxential.agri.modules.users.farmers.domain.model.Farmer] handled these before the split.
 *
 * [id] is null for a not-yet-persisted plot (DB assigns it via gen_random_uuid()); a non-null id
 * means an existing row, which is how the R2DBC layer tells insert from update.
 */
data class Farm(
    val id: UUID? = null,
    val farmerProfileId: UUID,
    val tenantId: UUID,
    val regionId: UUID? = null,
    val farmSize: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val location: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val landTenure: String? = null,
    val farmPhoto: String? = null,
    // Farm-photo location verification (computed server-side at save from the photo's EXIF GPS vs the
    // mapped boundary). photoVerified is null = unknown (no GPS in photo), false = GPS outside boundary.
    val photoLat: Double? = null,
    val photoLng: Double? = null,
    val photoVerified: Boolean? = null,
    val crops: String? = null,
    val farmCoordinates: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)

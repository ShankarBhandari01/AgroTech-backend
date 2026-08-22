package com.farmerxential.agri.modules.users.farms.domain.model

import java.time.LocalDateTime
import java.util.UUID

/**
 * Plain business model for a single production unit — a crop plot, a fish pond or a livestock
 * holding, told apart by [productionType]. A farmer owns zero-or-more of these (1:N with
 * farmer_profiles). [details]/[farmCoordinates] are raw JSON text — the R2DBC-specific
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
    val farmCoordinates: String? = null,
    /**
     * What this unit is. Defaulted rather than nullable: every row that existed before V47 is a crop
     * plot, and the column says so too.
     */
    val productionType: ProductionType = ProductionType.CROP,
    /**
     * The type-specific capture set, one field per type — each backed by its own table rather than a
     * jsonb blob, so the database enforces the vocabularies and [cropIds] can be joined to the same
     * `crops` rows `crop_health` keys on.
     *
     * Exactly one of these is populated for a given [productionType]; the others stay empty. That is
     * checked where the request is validated, not here — a model that could not represent a wrong
     * state would need a sealed hierarchy per type, and the row is one table either way.
     */
    val cropIds: List<UUID> = emptyList(),
    val fish: FishUnit? = null,
    val livestock: LivestockHolding? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)

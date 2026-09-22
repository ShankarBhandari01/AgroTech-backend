package com.farmerxential.agri.contracts.media

import java.time.OffsetDateTime
import java.util.UUID

/**
 * What a feature that ATTACHES files needs from media: adopt a staged upload, hold one for a draft,
 * read back where a photo was taken, and see what the authenticity check made of it.
 *
 * Not MediaService: upload and serve are the media feature's own routes, and nothing here uploads.
 */
interface MediaAttachments {

    /**
     * Adopt a staged file when the entity referencing it is saved. A null, blank or unknown key is
     * a no-op returning null, which is what makes a resubmitted form idempotent.
     */
    suspend fun promote(key: String?, ownerType: String? = null, ownerId: UUID? = null): PromotedMedia?

    /** Hold staged files past the sweep WITHOUT adopting them — for drafts, whose entity may never exist. */
    suspend fun retain(keys: Collection<String>, until: OffsetDateTime)

    /** EXIF position per storage key, as `key -> (lat, lng)`. Keys with no GPS are simply absent. */
    suspend fun gpsFor(keys: Collection<String>): Map<String, Pair<Double, Double>>

    /** The worst verdict against any photo of [entityIds], keyed by entity. Absent means none checked. */
    suspend fun worstAuthenticityByEntity(entityType: String, entityIds: Collection<UUID>): Map<UUID, PhotoVerdict>
}

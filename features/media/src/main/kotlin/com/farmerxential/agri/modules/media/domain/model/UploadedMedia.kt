package com.farmerxential.agri.modules.media.domain.model

import java.time.LocalDateTime
import java.util.UUID

/**
 * One uploaded file, as the domain sees it.
 *
 * exifLat/exifLng are the authoritative photo GPS, extracted server-side at upload — `promote`
 * returns this record precisely so a caller can verify a farm photo was taken where it claims.
 */
data class UploadedMedia(
    val storageKey: String,
    val tenantId: UUID,
    val kind: String,
    val contentType: String,
    val sizeBytes: Long,
    val originalName: String? = null,
    val exifLat: Double? = null,
    val exifLng: Double? = null,
    val takenAt: LocalDateTime? = null,
    val promoted: Boolean = false,
    val createdBy: UUID? = null,
    /** Spoken for until this instant — the staging sweep leaves it alone until then. */
    val retainUntil: LocalDateTime? = null,
    /** Exact fingerprint (V53). Null on rows the backfill has not reached, or bytes that would not decode. */
    val sha256: ByteArray? = null,
    /** 64-bit difference hash (V53). Compared by Hamming distance, never by equality. */
    val phash: Long? = null,
    /** Every EXIF tag worth keeping, as JSON text. Null when the file carried none. */
    val exif: String? = null,
    /** What adopted this file — "farmer" and the farmer's user id. Null while still staged. */
    val entityType: String? = null,
    val entityId: UUID? = null,
    val authenticity: PhotoAuthenticity? = null,
    val authenticityReasons: List<PhotoAuthenticityReason> = emptyList(),
    val createdAt: LocalDateTime = LocalDateTime.now(),
    /** Which document this is, for a VERIFICATION_DOCUMENT (V54). Null for a photograph. */
    val documentType: String? = null,
) {
    /**
     * ByteArray in a data class means the generated equals compares references, so two records of
     * the same row would be unequal. Nothing depends on that today, and a silent wrong answer later
     * is worth ten lines now.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UploadedMedia) return false
        return storageKey == other.storageKey &&
            tenantId == other.tenantId &&
            sha256.contentEquals(other.sha256) &&
            phash == other.phash &&
            entityId == other.entityId &&
            authenticity == other.authenticity
    }

    override fun hashCode(): Int = storageKey.hashCode()
}

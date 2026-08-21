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
)

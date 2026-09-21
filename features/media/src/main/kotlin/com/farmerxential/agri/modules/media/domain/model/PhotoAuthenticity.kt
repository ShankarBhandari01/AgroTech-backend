package com.farmerxential.agri.modules.media.domain.model

/**
 * What the authenticity check concluded about one photo.
 *
 * Three states, not two, and for the same reason `farms.photo_verified` is a nullable Boolean:
 * "we could not tell" is a different answer from "this is fine", and collapsing them makes an
 * absent camera into a clean bill of health.
 */
enum class PhotoAuthenticity {
    /** Compared against the tenant's other photos and found to be its own image. */
    CLEAN,

    /**
     * Nothing could be compared — the bytes did not decode, so there is no fingerprint. NOT the
     * verdict for a photo that merely arrived without EXIF: that is a [PhotoAuthenticityReason],
     * weighed with the others, because most honest photos have no EXIF either.
     */
    UNKNOWN,

    /** Worth a human looking at. Never an automatic rejection — see PhotoAuthenticityUseCase. */
    SUSPECT
}

package com.farmerxential.agri.modules.media.domain.model

/**
 * Why a photo was flagged. Recorded alongside the verdict because a bare SUSPECT tells a reviewer
 * to distrust a photo without telling them what to look at, and a flag nobody can act on is a flag
 * that gets clicked past.
 *
 * [strong] separates the two kinds of evidence. A duplicate is a fact about two files and stands on
 * its own. The rest are circumstantial — every one of them has an innocent explanation that is
 * common in the field — so they only add up to something in combination.
 */
enum class PhotoAuthenticityReason(val strong: Boolean, val explanation: String) {

    DUPLICATE_EXACT(
        strong = true,
        explanation = "Byte-identical to a photo already attached to a different farmer."
    ),

    DUPLICATE_SIMILAR(
        strong = true,
        explanation = "Visually near-identical to a photo already attached to a different farmer."
    ),

    /**
     * Weak on its own: a phone that strips metadata, a photo forwarded through a messaging app, or
     * a browser upload that re-encoded on the way out all land here, and all three are ordinary.
     */
    NO_CAMERA_METADATA(
        strong = false,
        explanation = "No camera make or model in the file — it was not uploaded straight from a camera."
    ),

    EDITED(
        strong = false,
        explanation = "The file names editing software rather than camera firmware."
    ),

    /** A photo from long before the registration it was attached to. */
    STALE_CAPTURE(
        strong = false,
        explanation = "Taken well before the record it was attached to."
    ),

    /** A clock set forward, or a timestamp written by hand. */
    FUTURE_CAPTURE(
        strong = false,
        explanation = "Taken at a time that has not happened yet."
    ),

    /**
     * The desk-fabrication signal, and the only circumstantial one that is hard to explain away —
     * though it still can be, by an unshared phone or a second device.
     */
    WORKER_ELSEWHERE(
        strong = false,
        explanation = "The uploader's tracked position was far from where the photo says it was taken."
    )
}

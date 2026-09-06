package com.farmerxential.agri.modules.media.domain.model

/** What an uploaded file is for — drives permissions, EXIF handling, and where it gets attached. */
enum class MediaKind {
    PROFILE_PICTURE,
    FARM_PHOTO,

    /**
     * An identity or ownership document backing a registration — see [DocumentType] for which one.
     *
     * The only kind that accepts a PDF, and the only one with no perceptual hash: a scan is not a
     * photograph, and "these two documents look alike" is true of every NIN slip ever issued. It is
     * still fingerprinted exactly, which is the check that matters here — the SAME NIN slip
     * attached to two farmers is not a near-miss, it is the fraud.
     */
    VERIFICATION_DOCUMENT;

    /** Photographs. These carry EXIF worth reading and are worth comparing perceptually. */
    val isPhoto: Boolean get() = this == PROFILE_PICTURE || this == FARM_PHOTO

    companion object {
        fun fromOrNull(raw: String?): MediaKind? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

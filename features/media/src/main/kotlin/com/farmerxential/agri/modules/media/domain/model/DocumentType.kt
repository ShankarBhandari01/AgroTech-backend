package com.farmerxential.agri.modules.media.domain.model

/**
 * Which identity or ownership document an upload is.
 *
 * Separate from [MediaKind], which says what an upload is FOR — kind drives handling (is it an
 * image, does it get a perceptual hash, where does it attach), document type drives meaning (whose
 * NIN slip is this). Folding the two together would mean every `when` over kind grew a branch each
 * time a new document was accepted, and a document type is exactly the thing that grows.
 *
 * Deliberately NOT a CHECK constraint in the database, unlike the fixed vocabularies V47 pins down.
 * Those come from a published framework and change when the framework does; this list grows every
 * time a market accepts another form of ID, and a migration per accepted document is a tax with no
 * payer. The enum validates on the way in; a value the enum no longer knows reads back as null.
 */
enum class DocumentType {
    /** The NIMC slip or card. The primary identity document in this market. */
    NIN_SLIP,
    VOTERS_CARD,
    DRIVERS_LICENSE,
    INTERNATIONAL_PASSPORT,
    BVN_SLIP,

    /** Ownership or tenure over the land, not identity of the person. */
    LAND_TITLE,
    PROOF_OF_ADDRESS,

    /** Anything a reviewer asked for that this list does not name yet. */
    OTHER;

    companion object {
        fun fromOrNull(raw: String?): DocumentType? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

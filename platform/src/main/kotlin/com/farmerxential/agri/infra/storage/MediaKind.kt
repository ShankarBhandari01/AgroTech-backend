package com.farmerxential.agri.infra.storage

/** What an uploaded file is for — drives permissions, EXIF handling, and where it gets attached. */
enum class MediaKind {
    PROFILE_PICTURE,
    FARM_PHOTO;

    companion object {
        fun fromOrNull(raw: String?): MediaKind? =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

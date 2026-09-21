package com.farmerxential.agri.modules.media.dto.response

/**
 * Result of a successful upload. `key` is what the client stores back on the entity (profilePicture /
 * farmPhoto). `exifLat/exifLng` are the server-extracted photo GPS (null when the image carries none);
 * `hasGps` lets the farm form show live "verified in boundary?" feedback. `url` is the relative serve
 * path — the client prefixes it with the API base for an <img src>.
 */
data class UploadedMediaResponse(
    val key: String,
    val contentType: String,
    val sizeBytes: Long,
    /** Which document this is, when the upload was a VERIFICATION_DOCUMENT. Null for a photograph. */
    val documentType: String? = null,
    val exifLat: Double?,
    val exifLng: Double?,
    val hasGps: Boolean,
    val url: String
)

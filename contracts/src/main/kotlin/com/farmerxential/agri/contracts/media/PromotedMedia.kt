package com.farmerxential.agri.contracts.media

/** An adopted file, carrying the server-extracted EXIF position. Either coordinate may be absent. */
data class PromotedMedia(val exifLat: Double?, val exifLng: Double?)

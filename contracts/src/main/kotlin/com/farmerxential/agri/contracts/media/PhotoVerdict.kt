package com.farmerxential.agri.contracts.media

/**
 * The authenticity check's conclusion about one entity's photos.
 *
 * Names rather than enums: the vocabulary belongs to the media feature, and every consumer here
 * only renders it.
 */
data class PhotoVerdict(val authenticity: String, val reasons: List<String>)

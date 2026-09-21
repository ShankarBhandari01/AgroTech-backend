package com.farmerxential.agri.modules.media.dto.response

import java.time.LocalDateTime

/**
 * One verification document, as a reviewer sees it.
 *
 * Carries the authenticity verdict alongside the document because this is the screen where the
 * decision gets made — the same reasoning that put the verdict on the review request. A NIN slip
 * flagged as byte-identical to another farmer's is the single most actionable thing this feature
 * produces, and it is worth nothing if the reviewer has to go looking for it.
 *
 * No bytes and no content: `url` is the existing tenant-scoped serve path, so a document is fetched
 * through the same authorisation as every other file rather than inlined into a list response.
 */
data class VerificationDocumentResponse(
    val key: String,
    val documentType: String?,
    val contentType: String,
    val sizeBytes: Long,
    val originalName: String?,
    val uploadedAt: LocalDateTime,
    val authenticity: String?,
    val authenticityReasons: List<String>,
    val url: String
)

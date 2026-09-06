package com.farmerxential.agri.modules.users.farmers.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * One submission of a farmer for verification, and where it ended up.
 *
 * Returned straight to the API — the same call [Farmer] makes. A response DTO identical to this
 * model field for field would be a file to keep in sync and nothing else.
 *
 * [submittedBy] is null for a farmer nobody put forward; [reviewedBy] is null while the request is
 * still open, and also on the rows V52 backfilled, where the outcome was recoverable from
 * farmer_profiles and the reviewer was not.
 */
data class FarmerReviewRequest(
    val id: UUID,
    val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String,
    val submittedBy: UUID?,
    /** [com.farmerxential.agri.core.enums.FarmerVerificationStatus] as stored. */
    val status: String,
    val rejectionReason: String?,
    val reviewedBy: UUID?,
    val reviewedAt: OffsetDateTime?,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime,
    /**
     * The worst photo-authenticity verdict on any photo of this farmer, and why (V53).
     *
     * Carried on the review request because this is the screen where somebody decides — a flag
     * raised at upload and stored where only a query can find it is a flag nobody acts on. Null
     * means no photo, or none checked yet; it is NOT a clean bill of health.
     */
    val photoAuthenticity: String? = null,
    val photoAuthenticityReasons: List<String> = emptyList()
)

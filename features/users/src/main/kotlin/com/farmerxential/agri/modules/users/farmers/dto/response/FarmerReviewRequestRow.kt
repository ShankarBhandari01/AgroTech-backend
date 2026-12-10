package com.farmerxential.agri.modules.users.farmers.dto.response

import java.time.OffsetDateTime
import java.util.UUID

/**
 * Raw R2DBC projection for the review-request reads that need the farmer's name.
 *
 * The name lives on `users` and is joined in rather than denormalised onto the request: unlike
 * submitted_by, a name is not evidence of anything — a worker looking at their submissions wants
 * the farmer's name as it is now, not as it was typed six months ago.
 *
 * Kept separate from FarmerReviewRequestEntity because that one is the table and this one is the
 * join, and separate from the domain model because the domain model is not R2DBC's to shape.
 */
data class FarmerReviewRequestRow(
    val id: UUID,
    val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String?,
    val submittedBy: UUID?,
    val status: String,
    val rejectionReason: String?,
    val reviewedBy: UUID?,
    val reviewedAt: OffsetDateTime?,
    val createdAt: OffsetDateTime,
    val updatedAt: OffsetDateTime
)

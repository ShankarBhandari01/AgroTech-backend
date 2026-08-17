package com.farmerxential.agri.core.events

/** Raised when a newly-registered farmer needs admin verification (created PENDING, not auto-approved). */
data class FarmerPendingReviewEvent(
    val farmerId: String,
    val tenantId: String,
    val farmerName: String
)

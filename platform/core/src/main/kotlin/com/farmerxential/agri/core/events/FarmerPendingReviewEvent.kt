package com.farmerxential.agri.core.events

/** Raised when a newly-registered farmer needs admin verification (created PENDING, not auto-approved). */
data class FarmerPendingReviewEvent(
    val farmerId: String,
    val tenantId: String,
    val farmerName: String,
    /**
     * Who registered them. Carried on the event rather than looked up by the listener because the
     * publisher already resolved it to write submitted_by on the review request — a second query
     * could disagree with the row if created_by were reassigned between the two.
     *
     * Null for a self-registration, which is also why the listener sends the worker notification
     * conditionally rather than always.
     */
    val submittedById: String? = null,
    /** Display name for [submittedById], so the reviewers' notification can name a person. */
    val submittedByName: String? = null
)

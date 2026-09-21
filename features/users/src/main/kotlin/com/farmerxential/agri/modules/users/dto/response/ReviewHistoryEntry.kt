package com.farmerxential.agri.modules.users.dto.response

import java.time.OffsetDateTime

/**
 * One round of verification a farmer has been through, as the profile screen tells it.
 *
 * A status column can say what a farmer IS. It cannot say who put them forward, who decided, when,
 * or that they were rejected in March and approved in May after the record was corrected — and
 * those are exactly the questions somebody opens a profile to answer. `farmer_review_requests`
 * records what HAPPENED; this is that record with the two user ids resolved to names.
 *
 * Both names are nullable and mean the same thing in either case — nobody, or somebody whose
 * account has since been deleted. [reviewedByName] is additionally null for every decision the V52
 * backfill imported, because the old shape knew the outcome and not the decider; the UI says
 * "recorded before reviewers were tracked" rather than inventing an admin.
 */
data class ReviewHistoryEntry(
    /** PENDING, APPROVED or REJECTED, as stored. */
    val status: String,
    /** Why it was rejected. Null for anything else. */
    val rejectionReason: String?,
    /** The extension worker who put this farmer forward. */
    val submittedByName: String?,
    /** The admin who decided. Null while the request is still open. */
    val reviewedByName: String?,
    /** When it was decided. Null while still open — the schema enforces that pairing. */
    val reviewedAt: OffsetDateTime?,
    /** When it was submitted. */
    val submittedAt: OffsetDateTime
)

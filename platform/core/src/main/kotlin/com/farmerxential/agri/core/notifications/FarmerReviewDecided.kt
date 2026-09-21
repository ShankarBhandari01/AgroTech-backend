package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * An admin approved or rejected a farmer, and the extension worker who submitted them is told.
 *
 * The other half of [FarmerPendingReview]: that one wakes the reviewers, this one closes the loop
 * with the one person waiting on the answer. Inbox and socket only — the worker is a logged-in user
 * of the product, so a row in their bell menu is the delivery; an SMS per approval would bill the
 * tenant for something the app already shows.
 *
 * Addressed by [audienceUserId], not by role. "EXTENSION_WORKER" would tell every worker in the
 * tenant how somebody else's submission went, which is both noise and another user's queue — the
 * exact failure AdminAudience warns about, in the direction of workers rather than farmers.
 */
data class FarmerReviewDecided(
    override val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String,
    /** [FarmerVerificationStatus], already uppercased by the caller. */
    val status: String,
    /** Why it was rejected. Null on approval. */
    val reason: String? = null,
    /** The extension worker who registered the farmer — `users.created_by`. */
    val workerId: UUID,
    /**
     * The decision, not the farmer, is what is unique here: a rejected farmer who is corrected and
     * re-approved must produce a second row, or the worker never hears about the approval.
     */
    override val dedupeKey: String = "farmer-review-decided:$farmerId:$status"
) : NotificationEvent {
    private val approved: Boolean get() = status == FarmerVerificationStatus.APPROVED.name

    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = if (approved) InboxSeverity.SUCCESS else InboxSeverity.WARNING
    override val inboxTitle: String get() = if (approved) "Farmer approved" else "Farmer rejected"
    override val inboxBody: String
        get() = if (approved) "$farmerName was approved and can now use their account."
        else "$farmerName was rejected" + (reason?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ".")
    override val inboxLink: String get() = "/dashboard/farmers?id=$farmerId"

    override val audienceUserId: UUID get() = workerId

    /**
     * `status` is the discriminator the browser switches on — the verification outcome rides in
     * `result`, so the frontend listens for one event name rather than one per decision.
     */
    override fun realtimePayload() = NotificationPayload(
        status = "FARMER_REVIEW_DECIDED",
        jobId = farmerId.toString(),
        tenantId = tenantId.toString(),
        taskType = "FARMER_REVIEW",
        result = mapOf(
            "farmerId" to farmerId.toString(),
            "farmerName" to farmerName,
            "verificationStatus" to status,
            "rejectionReason" to reason
        )
    )
}

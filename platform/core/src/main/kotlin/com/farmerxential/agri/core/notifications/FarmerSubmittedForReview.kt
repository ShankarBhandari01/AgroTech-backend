package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * The extension worker who registered a farmer is told the farmer went into the review queue.
 *
 * Completes the worker's side of the loop. [FarmerReviewDecided] already tells them how it went;
 * until this event there was nothing telling them it had been asked in the first place, so a
 * submission was silent from the moment they hit save until an admin got round to it — which on a
 * quiet day is the next morning. The worker had no way to distinguish "waiting" from "my form never
 * saved", and the only recovery was to re-register the farmer.
 *
 * Addressed by [audienceUserId], like [FarmerReviewDecided] and for the same reason: "EXTENSION_WORKER"
 * as a role would tell every worker in the tenant about a submission that is not theirs.
 *
 * Deliberately INFO, not WARNING. Nothing is wrong and nothing is required of the worker — the
 * counterpart that IS queue work, [FarmerPendingReview], goes to the reviewers at WARNING.
 */
data class FarmerSubmittedForReview(
    override val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String,
    /** The extension worker who registered them — `users.created_by`. */
    val workerId: UUID,
    /**
     * Keyed on the farmer alone, not on an attempt counter: re-saving the same registration must
     * not produce a second "submitted" row. A farmer corrected after a rejection and resubmitted
     * does re-open a review request, but the worker already learned the outcome through
     * [FarmerReviewDecided], which keys on the decision.
     */
    override val dedupeKey: String = "farmer-submitted-for-review:$farmerId"
) : NotificationEvent {
    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = InboxSeverity.INFO
    override val inboxTitle: String get() = "Farmer submitted for verification"
    override val inboxBody: String
        get() = "$farmerName was submitted and is waiting for an admin to verify them."

    /** The farmer's own record — the same place the decision notification lands. */
    override val inboxLink: String get() = "/dashboard/farmers?id=$farmerId"

    override val audienceUserId: UUID get() = workerId

    override fun realtimePayload() = NotificationPayload(
        status = "FARMER_SUBMITTED_FOR_REVIEW",
        jobId = farmerId.toString(),
        tenantId = tenantId.toString(),
        taskType = "FARMER_REVIEW",
        result = mapOf(
            "farmerId" to farmerId.toString(),
            "farmerName" to farmerName
        )
    )
}

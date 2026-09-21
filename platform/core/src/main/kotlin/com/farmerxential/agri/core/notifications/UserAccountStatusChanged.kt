package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * Somebody's account was enabled or disabled, and whoever registered them is told.
 *
 * The gap this closes: an extension worker registers a farmer, an admin later disables that
 * account, and the worker finds out by turning up at the farm. The worker is the person who has to
 * explain it, so they are the person who needs to know it happened.
 *
 * Addressed by [audienceUserId] — the creator specifically, not a role. Same reasoning as
 * [FarmerSubmittedForReview]: no other worker has any business seeing this account's history.
 */
data class UserAccountStatusChanged(
    override val tenantId: UUID,
    val userId: UUID,
    val userName: String,
    /** The new `users.status`, as stored. */
    val status: String,
    /** `users.created_by` — the person being told. */
    val creatorId: UUID,
    /**
     * Keyed on the status, so disabling and later re-enabling produces two notifications rather
     * than one. Flipping BACK to a status already notified is deduped, which is the deliberate
     * trade — the same shape [FarmerReviewDecided] uses, and for the same reason: the alternative
     * is a timestamp in the key, which makes every retry a new row.
     */
    override val dedupeKey: String = "user-status-changed:$userId:$status"
) : NotificationEvent {
    private val active: Boolean get() = status.equals("active", ignoreCase = true)

    override val writesToInbox: Boolean get() = true

    /** Losing access is the case somebody must act on; regaining it is a courtesy. */
    override val severity: InboxSeverity
        get() = if (active) InboxSeverity.SUCCESS else InboxSeverity.WARNING

    override val inboxTitle: String get() = if (active) "Account re-enabled" else "Account disabled"
    override val inboxBody: String
        get() = if (active) "$userName can sign in again."
        else "$userName's account was disabled and they can no longer sign in."

    override val inboxLink: String get() = "/dashboard/farmers?id=$userId"

    override val audienceUserId: UUID get() = creatorId

    override fun realtimePayload() = NotificationPayload(
        status = "USER_STATUS_CHANGED",
        jobId = userId.toString(),
        tenantId = tenantId.toString(),
        taskType = "USER_ACCOUNT",
        result = mapOf(
            "userId" to userId.toString(),
            "userName" to userName,
            "accountStatus" to status
        )
    )
}

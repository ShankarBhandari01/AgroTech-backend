package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * A farmer registered and needs verifying. Inbox and socket only — never email or SMS: this is
 * routine queue work for whoever is on shift, not something worth a message out of band.
 */
data class FarmerPendingReview(
    override val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String,
    /**
     * Who registered them, if anybody. A reviewer triaging a queue wants to know whose submission
     * this is before opening it — and a worker whose submissions are repeatedly rejected is a
     * pattern only visible if the queue says who submitted what.
     */
    val submittedByName: String? = null,
    override val dedupeKey: String = "farmer-pending-review:$farmerId"
) : NotificationEvent {
    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = InboxSeverity.WARNING
    override val inboxTitle: String get() = "Farmer pending review"
    override val inboxBody: String
        get() = submittedByName?.takeIf { it.isNotBlank() }
            ?.let { "$farmerName was registered by $it and needs verification." }
            ?: "$farmerName was registered and needs verification."
    override val inboxLink: String get() = "/dashboard/admin/reviews?farmerId=$farmerId"

    /** Reviewers only. An extension worker must not see another user's pending-review queue. */
    override val audienceRoles: List<String> get() = listOf("ADMIN", "SUPER_ADMIN", "OWNER")

    /**
     * `status` is the discriminator the browser switches on, so it keeps the exact string the
     * hand-built payload used — the frontend listens for "FARMER_PENDING_REVIEW" by name and a
     * rename here is a silent frontend break, not a compile error.
     */
    override fun realtimePayload() = NotificationPayload(
        status = "FARMER_PENDING_REVIEW",
        jobId = farmerId.toString(),
        tenantId = tenantId.toString(),
        taskType = "FARMER_REVIEW",
        result = mapOf(
            "farmerId" to farmerId.toString(),
            "farmerName" to farmerName,
            "submittedByName" to submittedByName
        )
    )
}

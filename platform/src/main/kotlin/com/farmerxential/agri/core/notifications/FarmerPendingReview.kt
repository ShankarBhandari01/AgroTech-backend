package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.util.UUID

/**
 * A farmer registered and needs verifying. Inbox and socket only — never email or SMS: this is
 * routine queue work for whoever is on shift, not something worth a message out of band.
 */
data class FarmerPendingReview(
    override val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String,
    override val dedupeKey: String = "farmer-pending-review:$farmerId"
) : NotificationEvent {
    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = InboxSeverity.WARNING
    override val inboxTitle: String get() = "Farmer pending review"
    override val inboxBody: String get() = "$farmerName was registered and needs verification."
    override val inboxLink: String get() = "/dashboard/admin/reviews?farmerId=$farmerId"

    /** Reviewers only. An extension worker must not see another user's pending-review queue. */
    override val inboxAudienceRoles: List<String> get() = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
}

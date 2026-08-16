package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.util.UUID

/**
 * A farmer crossed the vulnerability threshold. Goes to everyone in the tenant: an extension
 * worker in the field is exactly who should hear this, not only the admins.
 */
data class HighRiskFarmerDetected(
    override val tenantId: UUID,
    val farmerId: UUID,
    val riskScore: Double,
    val dominantHazard: String? = null,
    val recommendedAction: String? = null,
    /**
     * Nullable because the producing event does not carry it: `core.events.HighRiskFarmerDetectedEvent`
     * has farmerId, tenantId, riskScore, dominantHazard and recommendedAction, and no name. Looking
     * one up in the listener is possible — it already holds a FarmerRepositoryPort — but it costs a
     * query per alert to replace a word the deep link makes redundant.
     */
    val farmerName: String? = null,
    override val dedupeKey: String = "high-risk-farmer:$farmerId:${riskScore.toInt()}"
) : NotificationEvent {
    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = InboxSeverity.CRITICAL
    override val inboxTitle: String get() = "High risk farmer detected"
    override val inboxBody: String
        get() = "${farmerName ?: "A farmer"} crossed the vulnerability threshold at ${riskScore.toInt()}%" +
            (dominantHazard?.let { " — dominant hazard: $it." } ?: ".")
    override val inboxLink: String get() = "/dashboard/farmers?id=$farmerId"
    override val inboxAudienceRoles: List<String> get() = emptyList()
}

package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.infra.websocket.NotificationPayload
import java.util.UUID

/**
 * A farmer crossed the vulnerability threshold.
 *
 * The administrators of the tenant the farmer is registered with, and nobody else.
 *
 * Not an empty audience, which would mean EVERY authenticated user in the tenant — tenants have
 * FARMER logins, so that would tell one farmer another's holding is in trouble along with the risk
 * score behind it. And not extension workers either: a risk score is the organisation's assessment
 * of one of its farmers, and who acts on it is the admin's decision to route, not a field worker's
 * to read unprompted.
 *
 * The tenant half needs no expression here — delivery already requires the payload's tenant to
 * match the session's, so "the tenant the farmer is registered with" is structural.
 *
 * A farmer seeing an alert about their OWN farm is a reasonable thing to want and is not what this
 * does: role targeting cannot express "this farmer and no other". It would need per-user delivery,
 * which does not exist yet.
 *
 * The socket broadcast in PredictionEventListener carries the same audience. The two must agree —
 * a notification a user can see in the bell but not receive live, or the reverse, is a bug that
 * looks like flakiness.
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
    override val audienceRoles: List<String> get() = listOf("ADMIN", "SUPER_ADMIN", "OWNER")

    override fun realtimePayload() = NotificationPayload(
        status = "HIGH_RISK_FARMER_DETECTED",
        jobId = farmerId.toString(),
        tenantId = tenantId.toString(),
        result = mapOf(
            "riskScore" to riskScore,
            "dominantHazard" to dominantHazard,
            "recommendedAction" to recommendedAction
        )
    )
}

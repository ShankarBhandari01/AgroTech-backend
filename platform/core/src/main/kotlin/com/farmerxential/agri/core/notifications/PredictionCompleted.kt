package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * An ML job finished. Realtime only for now.
 *
 * [writesToInbox] is false deliberately rather than by omission: whether a completed prediction
 * belongs in the bell is a product question (the design spec argues yes), and flipping it is now a
 * one-line change on this event rather than a new code path. Left as-is so consolidating delivery
 * does not quietly also change what users see.
 *
 * `result` carries the whole model response — risk_score_percent, expected_loss_usd, the field id —
 * which is exactly why the audience is not empty. An empty audience means every authenticated
 * socket in the tenant, and tenants have farmer logins.
 */
data class PredictionCompleted(
    override val tenantId: UUID,
    val jobId: String,
    val taskType: String,
    val result: Any?,
    override val dedupeKey: String = "prediction-completed:$jobId"
) : NotificationEvent {
    override val audienceRoles: List<String> get() = ADMIN_AUDIENCE

    override fun realtimePayload() = NotificationPayload(
        status = "COMPLETED",
        jobId = jobId,
        tenantId = tenantId.toString(),
        taskType = taskType,
        result = result
    )
}

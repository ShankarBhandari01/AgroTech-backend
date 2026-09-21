package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * An ML job failed. Realtime only, admins of the job's tenant.
 *
 * The error text goes over the socket because the person watching is the one who retries it. It is
 * not written to the inbox for the same reason [PredictionRunning] is not: a failure that has
 * already been retried successfully is noise in a list someone reads later.
 */
data class PredictionFailed(
    override val tenantId: UUID,
    val jobId: String,
    val taskType: String,
    val error: String?,
    override val dedupeKey: String = "prediction-failed:$jobId"
) : NotificationEvent {
    override val audienceRoles: List<String> get() = ADMIN_AUDIENCE

    override fun realtimePayload() = NotificationPayload(
        status = "FAILED",
        jobId = jobId,
        tenantId = tenantId.toString(),
        taskType = taskType,
        error = error
    )
}

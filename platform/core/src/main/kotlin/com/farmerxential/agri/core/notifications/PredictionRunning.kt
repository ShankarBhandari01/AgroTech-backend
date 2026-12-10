package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

/**
 * An ML job started. Realtime only — [writesToInbox] stays false because job progress is not
 * history: a spinner that has already stopped spinning is not something anyone opens a bell menu
 * to read, and one row per started job would bury the notifications that matter.
 *
 * Admins of the job's tenant, like the rest of the lifecycle. Progress on a named job is still
 * information about one tenant's farm.
 */
data class PredictionRunning(
    override val tenantId: UUID,
    val jobId: String,
    val taskType: String,
    override val dedupeKey: String = "prediction-running:$jobId"
) : NotificationEvent {
    override val audienceRoles: List<String> get() = ADMIN_AUDIENCE

    override fun realtimePayload() = NotificationPayload(
        status = "RUNNING",
        jobId = jobId,
        tenantId = tenantId.toString(),
        taskType = taskType
    )
}

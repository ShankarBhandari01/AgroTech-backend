package com.farmerxential.agri.core.notifications

data class NotificationPayload(
    val status: String,
    val jobId: String,
    val tenantId: String,
    val taskType: String = "FARMER_RISK",
    val result: Any? = null,
    val error: String? = null,
    /**
     * Role names allowed to receive this message (e.g. ["ADMIN","SUPER_ADMIN","OWNER"] for admin-only
     * alerts). null/empty = delivered to every connected client in the tenant (the default). The socket
     * handler filters per session on the roles it captured at connect — so a targeted notification never
     * reaches clients outside the audience.
     */
    val audienceRoles: List<String>? = null,
    /**
     * One user id, when the message is for exactly one person whatever their role — e.g. telling the
     * extension worker who submitted a farmer how the review went. null = not per-user targeted.
     * ANDed with [audienceRoles], never an alternative to it.
     */
    val targetUserId: String? = null
)

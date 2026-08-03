package com.farmerxential.agri.infra.websocket

/** Realtime message pushed to a tenant's connected clients (e.g. prediction job status). */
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
    val audienceRoles: List<String>? = null
)

/**
 * Abstraction for pushing realtime notifications to clients. Producers (e.g. the prediction queue
 * consumer) depend on THIS, not on the WebSocket handler implementation — the transport (WebSocket
 * today, SSE/push tomorrow) can change without touching callers (Dependency Inversion).
 */
interface RealtimeNotificationPublisher {
    fun broadcastStatus(payload: NotificationPayload)
}

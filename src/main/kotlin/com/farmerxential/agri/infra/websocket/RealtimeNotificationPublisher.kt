package com.farmerxential.agri.infra.websocket

/** Realtime message pushed to a tenant's connected clients (e.g. prediction job status). */
data class NotificationPayload(
    val status: String,
    val jobId: String,
    val tenantId: String,
    val taskType: String = "FARMER_RISK",
    val result: Any? = null,
    val error: String? = null
)

/**
 * Abstraction for pushing realtime notifications to clients. Producers (e.g. the prediction queue
 * consumer) depend on THIS, not on the WebSocket handler implementation — the transport (WebSocket
 * today, SSE/push tomorrow) can change without touching callers (Dependency Inversion).
 */
interface RealtimeNotificationPublisher {
    fun broadcastStatus(payload: NotificationPayload)
}

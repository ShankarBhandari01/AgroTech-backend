package com.farmerxential.agri.core.notifications

/**
 * Abstraction for pushing realtime notifications to clients. Producers (e.g. the prediction queue
 * consumer) depend on THIS, not on the WebSocket handler implementation — the transport (WebSocket
 * today, SSE/push tomorrow) can change without touching callers (Dependency Inversion).
 */
interface RealtimeNotificationPublisher {
    fun broadcastStatus(payload: NotificationPayload)
}

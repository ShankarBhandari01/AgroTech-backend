package com.farmerxential.agri.core.notifications

/**
 * Sends a notification. THIS is what producers depend on — a farmer approval, an invite, a
 * prediction result — never [NotificationDispatcherImpl].
 *
 * The implementation is a sizeable thing: it resolves the audience, writes inbox rows, pushes over
 * the socket, renders per channel, and drives an outbox with retries. None of that is a caller's
 * business, and a caller that names the class can be tempted by any of it. Same rule as
 * [com.farmerxential.agri.infra.websocket.RealtimeNotificationPublisher], which is an interface for
 * the same reason: the transport underneath is free to change, and a test can stand in for two
 * methods where it cannot for eight collaborators.
 *
 * ## The one rule callers must know
 *
 * **Dispatch from the CALLER of a transactional method, never from inside it.** The reactive
 * AFTER_COMMIT hook does not fire (Spring binds it to a thread-local that reactive transactions do
 * not use), so a notification sent inside `@Transactional` goes out for a decision a later rollback
 * can still undo. [NotificationDispatcherImpl] documents the full history of that; the rule is here
 * because this is the file a caller reads.
 */
interface NotificationDispatcher {

    /**
     * Deliver [event] to every sink it declares: the in-app inbox, the realtime socket, and any
     * external channel its type routes to. Best-effort per sink — a failed push never fails the
     * inbox row, and neither fails the caller.
     */
    suspend fun dispatch(event: NotificationEvent)

    /** Live outbox rows for one notification, so the API can report what actually happened. */
    suspend fun statusOf(dedupeKey: String): List<Pair<String, String>>
}

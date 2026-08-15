package com.farmerxential.agri.core.notifications

/**
 * One delivery transport. Implementations are stateless and MUST NOT touch the database — the
 * dispatcher owns recipient resolution and the outbox owns durability.
 *
 * [send] signals failure by THROWING, deliberately: the outbox tells retryable from terminal by
 * exception type, and this repo's resilience4j annotations are already driven by exceptions rather
 * than return values.
 */
interface NotificationChannel {
    val type: NotificationChannelType

    /** Can this recipient physically be reached on this channel? A field check — no I/O. */
    fun canDeliver(recipient: Recipient): Boolean

    /** @return an opaque provider message id when the provider gives one, else null. */
    suspend fun send(recipient: Recipient, message: RenderedMessage): String?
}

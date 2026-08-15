package com.farmerxential.agri.core.notifications

import java.util.UUID

enum class NotificationChannelType { WEBSOCKET, EMAIL, SMS }

/**
 * A resolved destination. Built once by the dispatcher from the users row, so no channel
 * implementation ever touches a repository — that is what keeps channels stateless and trivially
 * testable, and what stops a provider adapter from quietly issuing queries per message.
 *
 * [userId] == null means "fan out to these roles in this tenant". Only WEBSOCKET can honour that;
 * EMAIL and SMS report false from [NotificationChannel.canDeliver] for such a recipient.
 */
data class Recipient(
    val tenantId: UUID,
    val userId: UUID?,
    val email: String?,
    val phone: String?,
    val audienceRoles: List<String> = emptyList()
)

/**
 * A rendered body for one channel. [subject], [fromName] and [replyTo] are meaningful only for EMAIL.
 */
data class RenderedMessage(
    val subject: String?,
    val body: String,
    /**
     * Display name on the From header — the organisation's, so the recipient sees who it is from.
     * The ADDRESS still belongs to the platform's verified sending domain, because a provider will
     * only send from a domain whose DKIM/SPF it publishes.
     */
    val fromName: String? = null,
    /**
     * Where a reply goes: the organisation's own contact address. This is how a tenant's email is
     * used without forging the sender — a reply reaches them rather than a no-reply mailbox.
     */
    val replyTo: String? = null,
    /** WEBSOCKET only: becomes NotificationPayload.result, which the dashboard already reads. */
    val data: Map<String, Any?> = emptyMap()
)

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

/** Retryable — network, 5xx, throttling. The outbox backs off and tries again. */
class TransientDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Terminal — malformed address, hard bounce, a 4xx no retry can fix. Goes straight to FAILED. */
class PermanentDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

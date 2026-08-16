package com.farmerxential.agri.core.notifications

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

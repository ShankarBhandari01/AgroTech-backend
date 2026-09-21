package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.notifications.NotificationPayload
import java.util.UUID

sealed interface NotificationEvent {
    val tenantId: UUID

    /** Stable per logical notification. Becomes the outbox UNIQUE key — see the outbox service. */
    val dedupeKey: String

    /**
     * Whether this event leaves a row in the in-app inbox.
     *
     * False for UserInvited and PasswordResetRequested: their recipient has not activated an
     * account yet, so there is no inbox for the row to sit in and nobody who could ever read it.
     */
    val writesToInbox: Boolean get() = false

    /**
     * Declared per event rather than derived from the type on the client, so adding an event
     * cannot silently render as `info` in a frontend that has not shipped yet.
     */
    val severity: InboxSeverity get() = InboxSeverity.INFO

    /** One line. The bell menu shows this in bold. */
    val inboxTitle: String get() = ""

    /** A sentence. Shown under the title, clamped to two lines. */
    val inboxBody: String get() = ""

    /** Where clicking it goes. Null when there is nowhere useful to send someone. */
    val inboxLink: String? get() = null

    /**
     * Who receives this notification, on EVERY sink it reaches — the inbox rows written for it and
     * the realtime push alike. EMPTY means every user in the tenant.
     *
     * One field, deliberately. This used to be declared twice, once here for the inbox and once as
     * `NotificationPayload.audienceRoles` at each broadcast site, with nothing linking them. They
     * diverged: an audit found three of five broadcast sites with no audience at all while their
     * inbox counterparts were restricted, so every socket in the tenant — farmer logins included —
     * received other farms' prediction results. Each site looked correct on its own. A producer can
     * no longer forget the audience because a producer no longer states it.
     */
    val audienceRoles: List<String> get() = emptyList()

    /**
     * One person, by id, when the audience is "this user and nobody else" — something a role can
     * never express. Set, it REPLACES the role fan-out for the inbox and narrows the socket push
     * to that user's own sessions; null (the default) leaves [audienceRoles] in charge.
     *
     * This is the per-user delivery path AdminAudience points at: the answer to "tell the worker
     * who submitted this farmer, and only them" is an id, not adding their role to a broadcast.
     */
    val audienceUserId: UUID? get() = null

    /**
     * The live message for this event, or null if it is not pushed over the socket.
     *
     * Returning the wire type directly keeps each event's realtime shape in one place instead of
     * five loose properties. The dispatcher overwrites `audienceRoles` from [audienceRoles] before
     * publishing, so an event cannot describe one audience here and another above.
     */
    fun realtimePayload(): NotificationPayload? = null
}

/**
 * Advisory notifications honour the tenant_settings toggles. Transactional ones never do.
 *
 * This is a rule, not a default. A tenant admin who unchecks "SMS alerts" must not thereby break
 * account activation for their whole organisation — the toggle is about advisory noise, and
 * treating it as a global mute would lock people out with no error anywhere.
 */
val NotificationEvent.isTransactional: Boolean
    get() = this is UserInvited || this is PasswordResetRequested

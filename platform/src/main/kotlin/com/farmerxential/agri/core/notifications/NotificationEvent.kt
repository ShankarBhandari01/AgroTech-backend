package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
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
     * Who receives an inbox row. EMPTY means every user in the tenant — the same convention
     * NotificationPayload.audienceRoles already uses for the socket.
     */
    val inboxAudienceRoles: List<String> get() = emptyList()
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

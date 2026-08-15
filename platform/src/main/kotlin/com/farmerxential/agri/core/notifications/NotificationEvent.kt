package com.farmerxential.agri.core.notifications

import java.util.UUID

sealed interface NotificationEvent {
    val tenantId: UUID

    /** Stable per logical notification. Becomes the outbox UNIQUE key — see the outbox service. */
    val dedupeKey: String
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

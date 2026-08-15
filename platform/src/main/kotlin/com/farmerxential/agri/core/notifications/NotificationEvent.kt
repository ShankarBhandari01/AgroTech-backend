package com.farmerxential.agri.core.notifications

import java.time.Instant
import java.util.UUID

/**
 * Something that happened and that somebody may need told about.
 *
 * A sealed interface rather than an enum plus a `Map<String, Any>` payload, so that a template
 * referencing a field the event does not carry is a compile error. With a map it would surface as
 * a blank space in a live SMS.
 */
sealed interface NotificationEvent {
    val tenantId: UUID

    /** Stable per logical notification. Becomes the outbox UNIQUE key — see the outbox service. */
    val dedupeKey: String
}

/**
 * An admin created a staff account. Carries the RAW activation token, which is therefore rendered
 * into the outbox body; see V29__notifications.sql for why that exposure is accepted and bounded.
 */
data class UserInvited(
    override val tenantId: UUID,
    val userId: UUID,
    val firstName: String,
    val activationToken: String,
    val expiresAt: Instant,
    val organizationName: String,
    override val dedupeKey: String = "user-invited:$userId:${expiresAt.epochSecond}"
) : NotificationEvent

/** An admin triggered a password reset for another user. */
data class PasswordResetRequested(
    override val tenantId: UUID,
    val userId: UUID,
    val firstName: String,
    val resetToken: String,
    val expiresAt: Instant,
    override val dedupeKey: String = "password-reset:$userId:${expiresAt.epochSecond}"
) : NotificationEvent

/**
 * Advisory notifications honour the tenant_settings toggles. Transactional ones never do.
 *
 * This is a rule, not a default. A tenant admin who unchecks "SMS alerts" must not thereby break
 * account activation for their whole organisation — the toggle is about advisory noise, and
 * treating it as a global mute would lock people out with no error anywhere.
 */
val NotificationEvent.isTransactional: Boolean
    get() = this is UserInvited || this is PasswordResetRequested

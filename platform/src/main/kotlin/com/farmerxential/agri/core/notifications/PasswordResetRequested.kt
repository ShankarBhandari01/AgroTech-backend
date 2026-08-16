package com.farmerxential.agri.core.notifications

import java.time.Instant
import java.util.UUID

/** An admin triggered a password reset for another user. */
data class PasswordResetRequested(
    override val tenantId: UUID,
    val userId: UUID,
    val firstName: String,
    val resetToken: String,
    val expiresAt: Instant,
    override val dedupeKey: String = "password-reset:$userId:${expiresAt.epochSecond}"
) : NotificationEvent

package com.farmerxential.agri.core.notifications

import java.time.Instant
import java.util.UUID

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

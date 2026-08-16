package com.farmerxential.agri.core.notifications

import java.util.UUID

/**
 * A resolved destination. Built once by the dispatcher from the users row, so no channel
 * implementation ever touches a repository — that is what keeps channels stateless and trivially
 * testable, and what stops a provider adapter from quietly issuing queries per message.
 *
 * [userId] == null means "fan out to these roles in this tenant", which EMAIL and SMS cannot
 * honour — both report false from [NotificationChannel.canDeliver] for such a recipient. Realtime
 * delivery, which can, is a sink on the dispatcher rather than a channel.
 */
data class Recipient(
    val tenantId: UUID,
    val userId: UUID?,
    val email: String?,
    val phone: String?,
    val audienceRoles: List<String> = emptyList()
)

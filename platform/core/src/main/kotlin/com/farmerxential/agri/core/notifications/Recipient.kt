package com.farmerxential.agri.core.notifications

import java.util.UUID

/**
 * A resolved destination. Built once by the dispatcher from the users row, so no channel
 * implementation ever touches a repository — that is what keeps channels stateless and trivially
 * testable, and what stops a provider adapter from quietly issuing queries per message.
 *
 * [userId] == null means the notification is audience-targeted rather than addressed to one
 * person. EMAIL and SMS cannot honour that — both report false from [NotificationChannel.canDeliver]
 * for such a recipient. The audience itself lives on the event, not here: this type carries the
 * resolved destination for a channel that needs one, and the roles never reached a channel.
 */
data class Recipient(
    val tenantId: UUID,
    val userId: UUID?,
    val email: String?,
    val phone: String?
)

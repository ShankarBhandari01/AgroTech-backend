package com.farmerxential.agri.modules.notifications.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import java.util.UUID

/**
 * Every method takes the caller's user id and every query filters on it. RLS scopes rows to the
 * tenant; this is what scopes them to the person, which RLS cannot express.
 */
interface NotificationService {
    suspend fun list(userId: UUID, unreadOnly: Boolean, page: Int, limit: Int): PagedResponse<Notification>
    suspend fun unreadCount(userId: UUID): Long
    suspend fun markRead(userId: UUID, id: UUID): Notification
    suspend fun markAllRead(userId: UUID): Long
    suspend fun dismiss(userId: UUID, id: UUID)
}

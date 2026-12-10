package com.farmerxential.agri.modules.notifications.domain.port

import com.farmerxential.agri.modules.notifications.domain.model.Notification
import kotlinx.coroutines.flow.Flow
import java.time.OffsetDateTime
import java.util.UUID

interface NotificationRepositoryPort {
    /** @return false when the (user, dedupe_key) pair already exists — a redispatch, not an error. */
    suspend fun insertIfAbsent(notification: Notification): Boolean

    fun findPage(userId: UUID, unreadOnly: Boolean, limit: Int, offset: Int): Flow<Notification>

    suspend fun count(userId: UUID, unreadOnly: Boolean): Long

    /** userId is a parameter, not an assumption: another user's id must miss, not leak. */
    suspend fun markRead(id: UUID, userId: UUID): Notification?

    /** @return how many were still unread. */
    suspend fun markAllRead(userId: UUID): Long

    suspend fun delete(id: UUID, userId: UUID): Boolean

    suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long
}

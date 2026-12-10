package com.farmerxential.agri.modules.notifications.domain.usecase.impl

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationService
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@Service
class NotificationServiceImpl(
    private val repository: NotificationRepositoryPort
) : NotificationService {

    override suspend fun list(userId: UUID, unreadOnly: Boolean, page: Int, limit: Int): PagedResponse<Notification> {
        // Clamped, not trusted: limit=100000 is one request that holds a connection from a pool
        // the whole application shares.
        val safeLimit = limit.coerceIn(1, MAX_PAGE_SIZE)
        val safePage = page.coerceAtLeast(1)
        return PagedResponse(
            data = repository.findPage(userId, unreadOnly, safeLimit, (safePage - 1) * safeLimit).toList(),
            page = safePage,
            limit = safeLimit,
            total = repository.count(userId, unreadOnly)
        )
    }

    override suspend fun unreadCount(userId: UUID): Long = repository.count(userId, unreadOnly = true)

    override suspend fun markRead(userId: UUID, id: UUID): Notification =
        repository.markRead(id, userId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Notification $id not found")

    override suspend fun markAllRead(userId: UUID): Long = repository.markAllRead(userId)

    override suspend fun dismiss(userId: UUID, id: UUID) {
        if (!repository.delete(id, userId)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Notification $id not found")
        }
    }

    private companion object {
        const val MAX_PAGE_SIZE = 100
    }
}

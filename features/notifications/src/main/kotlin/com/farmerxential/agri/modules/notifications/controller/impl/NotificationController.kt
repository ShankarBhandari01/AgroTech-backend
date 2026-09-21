package com.farmerxential.agri.modules.notifications.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.notifications.controller.NotificationApi
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationService
import com.farmerxential.agri.modules.notifications.dto.response.MarkedCountResponse
import com.farmerxential.agri.modules.notifications.dto.response.NotificationResponse
import com.farmerxential.agri.modules.notifications.dto.response.UnreadCountResponse
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class NotificationController(
    private val service: NotificationService
) : NotificationApi {

    override suspend fun list(
        user: CurrentUser,
        @RequestParam(defaultValue = "false") unreadOnly: Boolean,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<NotificationResponse>> {
        val result = service.list(user.userId, unreadOnly, page, limit)
        return ApiResponse(
            message = "Notifications retrieved",
            data = PagedResponse(
                data = result.data.map(NotificationResponse::from),
                page = result.page,
                limit = result.limit,
                total = result.total
            )
        )
    }

    override suspend fun unreadCount(user: CurrentUser): ApiResponse<UnreadCountResponse> =
        ApiResponse(message = "Unread count retrieved", data = UnreadCountResponse(service.unreadCount(user.userId)))

    override suspend fun markRead(user: CurrentUser, @PathVariable id: UUID): ApiResponse<NotificationResponse> =
        ApiResponse(message = "Notification marked read", data = NotificationResponse.from(service.markRead(user.userId, id)))

    override suspend fun markAllRead(user: CurrentUser): ApiResponse<MarkedCountResponse> =
        ApiResponse(message = "All notifications marked read", data = MarkedCountResponse(service.markAllRead(user.userId)))

    override suspend fun dismiss(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing> {
        service.dismiss(user.userId, id)
        return ApiResponse(message = "Notification dismissed", data = null)
    }
}

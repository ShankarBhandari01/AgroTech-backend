package com.farmerxential.agri.modules.notifications.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.notifications.dto.response.MarkedCountResponse
import com.farmerxential.agri.modules.notifications.dto.response.NotificationResponse
import com.farmerxential.agri.modules.notifications.dto.response.UnreadCountResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * The caller's own inbox.
 *
 * Deliberately NOT behind a @PreAuthorize permission. Every authenticated user has an inbox, and
 * gating it on a permission no role currently grants would 403 everybody — the trap Authz
 * documents for the session endpoints. Authentication is enforced by SecurityConfig's
 * anyExchange().authenticated(), and ownership by the user id on every query.
 */
@Tag(name = "Notifications", description = "The signed-in user's notification inbox")
@RequestMapping("/notifications")
interface NotificationApi {

    @Operation(summary = "List the caller's notifications, newest first")
    @GetMapping
    suspend fun list(
        user: CurrentUser,
        @RequestParam(defaultValue = "false") unreadOnly: Boolean,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<NotificationResponse>>

    @Operation(summary = "How many unread notifications the caller has")
    @GetMapping("/unread-count")
    suspend fun unreadCount(user: CurrentUser): ApiResponse<UnreadCountResponse>

    @Operation(summary = "Mark one notification read")
    @PatchMapping("/{id}/read")
    suspend fun markRead(user: CurrentUser, @PathVariable id: UUID): ApiResponse<NotificationResponse>

    @Operation(summary = "Mark every unread notification read")
    @PatchMapping("/read-all")
    suspend fun markAllRead(user: CurrentUser): ApiResponse<MarkedCountResponse>

    @Operation(summary = "Dismiss a notification")
    @DeleteMapping("/{id}")
    suspend fun dismiss(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing>
}

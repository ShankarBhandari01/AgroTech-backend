package com.farmerxential.agri.modules.auth.domain.usecase

/**
 * One row of the admin "Online" tab. [deviceCount] is live WebSocket connections (tabs), which is
 * why it can exceed the number of device sessions.
 */
data class OnlineUserInfo(
    val userId: String,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val roles: List<String>,
    val deviceCount: Int,
    val lastActiveAt: String?,
    val ipAddress: String?,
    val userAgent: String?
)

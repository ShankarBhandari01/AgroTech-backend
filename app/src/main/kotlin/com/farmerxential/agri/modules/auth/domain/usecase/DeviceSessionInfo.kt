package com.farmerxential.agri.modules.auth.domain.usecase

data class DeviceSessionInfo(
    val sessionId: String,
    val userId: String,
    val tenantId: String,
    val userAgent: String,
    val ipAddress: String,
    val lastActiveAt: String,
    val isCurrent: Boolean
)

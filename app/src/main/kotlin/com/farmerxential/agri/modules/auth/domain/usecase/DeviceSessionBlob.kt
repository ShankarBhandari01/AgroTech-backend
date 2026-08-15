package com.farmerxential.agri.modules.auth.domain.usecase

data class DeviceSessionBlob(
    val sessionId: String,
    val userId: String,
    val tenantId: String,
    val userAgent: String,
    val ipAddress: String,
    val lastActiveAt: String
)

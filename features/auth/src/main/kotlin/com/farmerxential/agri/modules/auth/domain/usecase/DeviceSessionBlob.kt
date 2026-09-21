package com.farmerxential.agri.modules.auth.domain.usecase

/**
 * A live device session as stored in Redis.
 *
 * [userAgent] and [ipAddress] are nullable, matching the columns and the domain record they end up
 * in: they may genuinely not be known. They used to arrive as the literal strings "Unknown Device"
 * and "Unknown IP", which is a session record asserting a specific untrue thing about where someone
 * signed in from. Nullable with a default also keeps blobs written by the previous version
 * readable — they always carry both fields.
 */
data class DeviceSessionBlob(
    val sessionId: String,
    val userId: String,
    val tenantId: String,
    val userAgent: String? = null,
    val ipAddress: String? = null,
    val lastActiveAt: String
)

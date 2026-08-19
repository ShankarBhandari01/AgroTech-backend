package com.farmerxential.agri.modules.auth.domain.usecase

/**
 * One active device session, as the "signed in on" list shows it.
 *
 * [userAgent] and [ipAddress] are nullable all the way through — a session whose client could not
 * be identified says so, rather than reporting "Unknown Device" from "Unknown IP" as though those
 * were a real browser and a real address. Callers render the absence; they do not fill it in.
 */
data class DeviceSessionInfo(
    val sessionId: String,
    val userId: String,
    val tenantId: String,
    val userAgent: String?,
    val ipAddress: String?,
    val lastActiveAt: String,
    val isCurrent: Boolean
)

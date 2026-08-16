package com.farmerxential.agri.modules.auth.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * The durable mirror of a session, as the domain sees it.
 *
 * Redis is the primary store; this row exists so a cold cache does not log everyone out. The entity
 * additionally carries a refresh-token hash and audit timestamps, which nothing in the domain reads.
 */
data class DeviceSessionRecord(
    val sessionId: UUID,
    val userId: UUID,
    val tenantId: UUID,
    val expiresAt: OffsetDateTime,
    val ipAddress: String? = null,
    val userAgent: String? = null,
    val isRevoked: Boolean = false,
)

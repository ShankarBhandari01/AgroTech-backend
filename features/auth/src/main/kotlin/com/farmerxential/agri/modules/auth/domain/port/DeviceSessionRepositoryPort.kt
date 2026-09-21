package com.farmerxential.agri.modules.auth.domain.port

import com.farmerxential.agri.modules.auth.domain.model.DeviceSessionRecord
import java.util.UUID

/**
 * Durable session rows. Only the four operations the domain actually performs — the Spring Data
 * repository behind it also exposes per-user lookups that no caller uses.
 */
interface DeviceSessionRepositoryPort {
    suspend fun save(session: DeviceSessionRecord)
    suspend fun findActiveById(sessionId: UUID): DeviceSessionRecord?
    suspend fun revokeById(sessionId: UUID)
    suspend fun touchLastActive(sessionId: UUID)
}

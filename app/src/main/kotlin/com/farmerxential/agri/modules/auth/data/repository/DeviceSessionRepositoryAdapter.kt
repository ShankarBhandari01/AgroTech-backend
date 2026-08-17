package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.data.entity.UserSessionEntity
import com.farmerxential.agri.modules.auth.domain.model.DeviceSessionRecord
import com.farmerxential.agri.modules.auth.domain.port.DeviceSessionRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class DeviceSessionRepositoryAdapter(
    private val repository: UserSessionR2dbcRepository,
) : DeviceSessionRepositoryPort {

    override suspend fun save(session: DeviceSessionRecord) {
        repository.save(
            UserSessionEntity(
                sessionId = session.sessionId,
                userId = session.userId,
                tenantId = session.tenantId,
                ipAddress = session.ipAddress,
                userAgent = session.userAgent,
                expiresAt = session.expiresAt,
                // The natural key is client-assigned, so Spring Data must be told this is an INSERT;
                // without it a non-null id reads as an existing row and the UPDATE matches nothing.
            ).apply { isNewRecord = true }
        )
    }

    override suspend fun findActiveById(sessionId: UUID): DeviceSessionRecord? =
        repository.findActiveById(sessionId)?.let {
            DeviceSessionRecord(
                sessionId = it.sessionId,
                userId = it.userId,
                tenantId = it.tenantId,
                expiresAt = it.expiresAt,
                ipAddress = it.ipAddress,
                userAgent = it.userAgent,
                isRevoked = it.isRevoked,
            )
        }

    override suspend fun revokeById(sessionId: UUID) = repository.revokeById(sessionId)

    override suspend fun touchLastActive(sessionId: UUID) = repository.touchLastActive(sessionId)
}

package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.data.entity.UserInviteTokenR2dbcRepository
import com.farmerxential.agri.modules.auth.domain.model.InviteToken
import com.farmerxential.agri.modules.auth.domain.port.InviteTokenRepositoryPort
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

@Component
class InviteTokenRepositoryAdapter(
    private val repository: UserInviteTokenR2dbcRepository,
) : InviteTokenRepositoryPort {

    override suspend fun findByTokenHash(tokenHash: String): InviteToken? =
        repository.findByTokenHash(tokenHash)?.let {
            InviteToken(userId = it.userId, tenantId = it.tenantId, purpose = it.purpose)
        }

    override suspend fun insertToken(
        id: UUID,
        tenantId: UUID,
        userId: UUID,
        tokenHash: String,
        purpose: String,
        expiresAt: OffsetDateTime,
        createdBy: UUID?,
    ): Long = repository.insertToken(id, tenantId, userId, tokenHash, purpose, expiresAt, createdBy)

    override suspend fun consume(tokenHash: String): Long = repository.consume(tokenHash)

    override suspend fun revokeLiveTokens(userId: UUID, purpose: String): Long =
        repository.revokeLiveTokens(userId, purpose)
}

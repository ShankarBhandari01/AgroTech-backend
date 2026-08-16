package com.farmerxential.agri.modules.auth.domain.port

import com.farmerxential.agri.modules.auth.domain.model.InviteToken
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Storage for single-use activation and reset tokens.
 *
 * [consume] returns the number of rows it claimed rather than a boolean because the caller depends
 * on the distinction being atomic: the guard lives in the UPDATE, so whoever gets 1 has genuinely
 * spent the token and a concurrent replay gets 0.
 */
interface InviteTokenRepositoryPort {
    suspend fun findByTokenHash(tokenHash: String): InviteToken?
    suspend fun insertToken(
        id: UUID,
        tenantId: UUID,
        userId: UUID,
        tokenHash: String,
        purpose: String,
        expiresAt: OffsetDateTime,
        createdBy: UUID?,
    ): Long
    suspend fun consume(tokenHash: String): Long
    suspend fun revokeLiveTokens(userId: UUID, purpose: String): Long
}

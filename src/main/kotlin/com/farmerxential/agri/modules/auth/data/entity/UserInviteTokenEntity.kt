package com.farmerxential.agri.modules.auth.data.entity

import kotlinx.coroutines.flow.Flow
import org.springframework.data.annotation.Id
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

/**
 * A single-use, time-limited activation or reset token.
 *
 * Only the SHA-256 [tokenHash] is stored, never the raw token: a database dump must not be a set of
 * live credentials, and lookup is always BY hash so the raw value is never a search term either.
 */
@Table("user_invite_tokens")
data class UserInviteTokenEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column("tenant_id") val tenantId: UUID,
    @Column("user_id") val userId: UUID,
    @Column("token_hash") val tokenHash: String,
    @Column("purpose") val purpose: String,
    @Column("expires_at") val expiresAt: OffsetDateTime,
    @Column("used_at") val usedAt: OffsetDateTime? = null,
    @Column("created_by") val createdBy: UUID? = null,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now()
)

object InviteTokenPurpose {
    const val ACTIVATION = "ACTIVATION"
    const val PASSWORD_RESET = "PASSWORD_RESET"
}

@Repository
interface UserInviteTokenR2dbcRepository : CoroutineCrudRepository<UserInviteTokenEntity, UUID> {

    suspend fun findByTokenHash(tokenHash: String): UserInviteTokenEntity?

    /**
     * Explicit INSERT rather than save(): the id is assigned in application code, and Spring Data
     * reads a non-null id as "existing row" and issues an UPDATE that matches nothing — the token
     * would silently never be stored, and every activation link would then be invalid.
     */
    @Modifying
    @Query(
        """
        INSERT INTO user_invite_tokens (id, tenant_id, user_id, token_hash, purpose, expires_at, created_by)
        VALUES (:id, :tenantId, :userId, :tokenHash, :purpose, :expiresAt, :createdBy)
        """
    )
    suspend fun insertToken(
        id: UUID,
        tenantId: UUID,
        userId: UUID,
        tokenHash: String,
        purpose: String,
        expiresAt: OffsetDateTime,
        createdBy: UUID?
    ): Long

    /**
     * Consume the token, but only if it is still live — unused and unexpired.
     *
     * The conditions are in the UPDATE rather than in a preceding SELECT on purpose: check-then-act
     * lets two concurrent submissions of the same link both pass the check. Whoever gets a row back
     * here has genuinely consumed it; the loser gets 0 and is told the link is spent.
     */
    @Modifying
    @Query(
        """
        UPDATE user_invite_tokens
           SET used_at = now()
         WHERE token_hash = :tokenHash AND used_at IS NULL AND expires_at > now()
        """
    )
    suspend fun consume(tokenHash: String): Long

    /**
     * Retires any live token of the same purpose for a user. A freshly issued invite must make the
     * previous link stop working — otherwise "resend" quietly leaves every earlier link valid, and
     * an old message forwarded to the wrong person still opens the account.
     */
    @Modifying
    @Query(
        """
        UPDATE user_invite_tokens
           SET used_at = now()
         WHERE user_id = :userId AND purpose = :purpose AND used_at IS NULL
        """
    )
    suspend fun revokeLiveTokens(userId: UUID, purpose: String): Long

    @Query("DELETE FROM user_invite_tokens WHERE expires_at < :before")
    @Modifying
    suspend fun deleteExpiredBefore(before: OffsetDateTime): Long

    fun findAllByUserId(userId: UUID): Flow<UserInviteTokenEntity>
}

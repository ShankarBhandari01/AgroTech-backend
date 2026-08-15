package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.modules.auth.data.entity.InviteTokenPurpose
import com.farmerxential.agri.modules.auth.data.entity.UserInviteTokenEntity
import com.farmerxential.agri.modules.auth.data.entity.UserInviteTokenR2dbcRepository
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.OffsetDateTime
import java.util.Base64
import java.util.UUID

/**
 * Mints and consumes activation / password-reset tokens.
 *
 * This is what replaces mailing a generated password. A password sent to someone persists in the
 * provider's message log, in their mailbox and on every device that syncs it, with no way to recall
 * it — and the admin who generated it knows it, which makes every audit row for that user
 * repudiable. A token expires, is single-use, and is never known to anybody but its recipient.
 */
@Service
class InviteTokenService(
    private val repository: UserInviteTokenR2dbcRepository,
    private val userRepository: UserRepositoryPort,
    private val auditLogService: com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService,
    @Value("\${notifications.invite-token-hours:72}") private val activationHours: Long,
    @Value("\${notifications.reset-token-minutes:45}") private val resetMinutes: Long
) {
    private val logger = LoggerFactory.getLogger(InviteTokenService::class.java)
    private val random = SecureRandom()

    data class IssuedToken(val rawToken: String, val expiresAt: OffsetDateTime)

    /**
     * Issues a token and retires any earlier live one for the same purpose.
     *
     * @return the RAW token. It exists in memory here and in the rendered message, and nowhere else
     *   — only its hash is persisted, so this value can never be recovered afterwards.
     */
    suspend fun issue(
        tenantId: UUID,
        userId: UUID,
        purpose: String,
        createdBy: UUID? = null
    ): IssuedToken {
        // A new link must invalidate the old one; otherwise "resend invite" leaves every previous
        // link working, and a forwarded old message still opens the account.
        repository.revokeLiveTokens(userId, purpose)

        val raw = generateToken()
        val expiresAt = OffsetDateTime.now().plusMinutes(
            // An activation is expected to sit in an inbox until someone gets round to it; a reset
            // is a response to something happening right now, so its window is much shorter.
            if (purpose == InviteTokenPurpose.PASSWORD_RESET) resetMinutes else activationHours * 60
        )

        repository.insertToken(
            id = UUID.randomUUID(),
            tenantId = tenantId,
            userId = userId,
            tokenHash = hash(raw),
            purpose = purpose,
            expiresAt = expiresAt,
            createdBy = createdBy
        )
        logger.info("Issued {} token for user {} valid until {}", purpose, userId, expiresAt)
        return IssuedToken(raw, expiresAt)
    }

    /**
     * Consumes a token and sets the password in one go.
     *
     * @return the user id whose password was set, or null if the token was unknown, expired or
     *   already spent — the caller must not distinguish those three to the client, since doing so
     *   turns this endpoint into an oracle for which tokens exist.
     */
    suspend fun redeem(rawToken: String, newPassword: String): UUID? {
        val tokenHash = hash(rawToken)

        // The hash is the only thing the link carries; which tenant it belongs to is a column on the
        // row being looked up. So this one read cannot be tenant-scoped, and is deliberately the
        // narrowest possible platform-scope span — everything after it runs as the token's tenant.
        val token = TenantContext.withPlatformScope { repository.findByTokenHash(tokenHash) } ?: return null

        return TenantContext.withTenant(token.tenantId.toString()) { consumeAndSet(tokenHash, token, newPassword) }
    }

    private suspend fun consumeAndSet(tokenHash: String, token: UserInviteTokenEntity, newPassword: String): UUID? {
        // Consume first. If this returns 0 the token was already used or expired, and no password
        // is set — the alternative order would let a replayed link reset the password twice.
        if (repository.consume(tokenHash) == 0L) return null

        val user = userRepository.findById(token.userId) ?: return null
        userRepository.saveChanged(
            user,
            user.copy(
                passwordHash = PasswordUtils.hashPassword(newPassword),
                // Activation is also what enables the account: RegisterUserUseCase disables a
                // pending user, and without this they would set a password and still be refused.
                status = "active"
            )
        )
        logger.info("Token {} redeemed for user {}", token.purpose, token.userId)

        // Setting a password from an emailed link is worth a record, and this is the only place
        // that knows both who did it and which organisation they belong to — the request carries no
        // JWT, so AuditLogWebFilter cannot attribute it. Best-effort: a failed audit write must
        // never leave someone unable to activate their account.
        runCatching {
            auditLogService.recordLog(
                token.tenantId.toString(),
                CreateAuditLogRequest(
                    userId = token.userId,
                    action = if (token.purpose == InviteTokenPurpose.PASSWORD_RESET) "PASSWORD_RESET" else "ACTIVATE",
                    resource = "auth/activate",
                    status = "SUCCESS",
                )
            )
        }.onFailure { logger.warn("Failed to audit {} for user {}: {}", token.purpose, token.userId, it.message) }

        return token.userId
    }

    /** 256 bits from a CSPRNG, URL-safe. Long enough that guessing is not a threat model. */
    private fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun hash(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val TOKEN_BYTES = 32
    }
}

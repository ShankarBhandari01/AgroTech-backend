package com.farmerxential.agri.modules.auth.service

import com.farmerxential.agri.infra.database.entity.UserSessionEntity
import com.farmerxential.agri.modules.auth.repository.UserSessionR2dbcRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.redisson.api.RedissonClient
import org.redisson.client.codec.Codec
import org.redisson.codec.TypedJsonJacksonCodec
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Session blob cached per sessionId in Redis — mirrors Nest's user_session:{sessionId} shape
 * (login.usecase.ts). Field names are cleaned up vs Nest's own blob (which confusingly reuses
 * "id" to mean userId) — this uses explicit sessionId/userId throughout.
 */
data class DeviceSessionBlob(
    val sessionId: String,
    val userId: String,
    val tenantId: String,
    val userAgent: String,
    val ipAddress: String,
    val lastActiveAt: String
)

data class DeviceSessionInfo(
    val sessionId: String,
    val userId: String,
    val tenantId: String,
    val userAgent: String,
    val ipAddress: String,
    val lastActiveAt: String,
    val isCurrent: Boolean
)

/**
 * The self-service, per-device session feature living at NestJS's AuthController /auth/sessions*
 * routes — genuinely distinct from the existing SessionService (single Redis slot keyed by
 * userId, backing the admin-wide session view and the earlier-built self-service /sessions/{id}
 * controller). That existing service and its two consumers (AdminSessionController and the old
 * SessionController) are left completely untouched — this is a new, parallel service, not a
 * replacement, so as not to risk regressing already-working, tested functionality. A user's
 * login now populates BOTH the old per-userId slot (for backward compat with the admin view) and
 * this new per-sessionId tracking (for genuine multi-device support) — a known duplication,
 * flagged as a follow-up cleanup opportunity rather than silently left unexplained.
 */
interface DeviceSessionService {
    suspend fun createSession(sessionId: String, userId: String, tenantId: String, userAgent: String, ipAddress: String)
    suspend fun getUserSessions(userId: String, currentSessionId: String?): List<DeviceSessionInfo>
    suspend fun revokeSessionForUser(userId: String, targetSessionId: String): Boolean
    suspend fun revokeAllOtherSessions(userId: String, currentSessionId: String)
    suspend fun revokeSession(sessionId: String)
    suspend fun issueRefreshToken(sessionId: String): String
    suspend fun validateAndRotateRefreshToken(sessionId: String, presentedToken: String): String?
    suspend fun getUserIdForSession(sessionId: String): String?
}

@Service
class DeviceSessionServiceImpl(
    private val redissonClient: RedissonClient,
    private val userSessionRepository: UserSessionR2dbcRepository,
    objectMapper: ObjectMapper
) : DeviceSessionService {

    private val blobCodec: Codec = TypedJsonJacksonCodec(DeviceSessionBlob::class.java, objectMapper)
    private val logger = LoggerFactory.getLogger(DeviceSessionServiceImpl::class.java)

    override suspend fun createSession(sessionId: String, userId: String, tenantId: String, userAgent: String, ipAddress: String) {
        val blob = DeviceSessionBlob(
            sessionId = sessionId,
            userId = userId,
            tenantId = tenantId,
            userAgent = userAgent,
            ipAddress = ipAddress,
            lastActiveAt = OffsetDateTime.now().toString()
        )
        redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).set(blob, SESSION_TTL)
        redissonClient.getBucket<String>(refreshKey(sessionId)).set(UUID.randomUUID().toString(), REFRESH_TOKEN_TTL)

        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        userSet.add(sessionId)
        userSet.expire(SESSION_TTL)

        // Durable Postgres backup, best-effort — matches Nest's own try/catch-and-log-only
        // treatment in login.usecase.ts, since this is a fallback path for when Redis is cold,
        // not the primary source of truth.
        try {
            userSessionRepository.save(
                UserSessionEntity(
                    sessionId = UUID.fromString(sessionId),
                    userId = UUID.fromString(userId),
                    tenantId = UUID.fromString(tenantId),
                    ipAddress = ipAddress,
                    userAgent = userAgent,
                    expiresAt = OffsetDateTime.now().plus(SESSION_TTL)
                ).apply { isNewRecord = true }
            )
        } catch (e: Exception) {
            logger.warn("Failed to persist durable session row for session $sessionId: ${e.message}")
        }
    }

    override suspend fun getUserSessions(userId: String, currentSessionId: String?): List<DeviceSessionInfo> {
        val sessionIds = redissonClient.getSet<String>(userSessionsSetKey(userId)).readAll()
        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))

        val sessions = sessionIds.mapNotNull { sid ->
            val blob = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sid), blobCodec).get()
            if (blob == null) {
                // Stale sessionId (expired/evicted from Redis) — clean up the set membership,
                // matching Nest's own cleanup-on-read behavior in auth.service.ts.
                userSet.remove(sid)
                null
            } else {
                DeviceSessionInfo(
                    sessionId = blob.sessionId,
                    userId = blob.userId,
                    tenantId = blob.tenantId,
                    userAgent = blob.userAgent,
                    ipAddress = blob.ipAddress,
                    lastActiveAt = blob.lastActiveAt,
                    isCurrent = sid == currentSessionId
                )
            }
        }

        return sessions.sortedWith(
            compareByDescending<DeviceSessionInfo> { it.isCurrent }.thenByDescending { it.lastActiveAt }
        )
    }

    override suspend fun revokeSessionForUser(userId: String, targetSessionId: String): Boolean {
        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        if (!userSet.contains(targetSessionId)) return false

        deleteSessionKeys(targetSessionId)
        userSet.remove(targetSessionId)
        userSessionRepository.revokeById(UUID.fromString(targetSessionId))
        return true
    }

    override suspend fun revokeAllOtherSessions(userId: String, currentSessionId: String) {
        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        val sessionIds = userSet.readAll()
        for (sid in sessionIds) {
            if (sid == currentSessionId) continue
            deleteSessionKeys(sid)
            userSet.remove(sid)
            userSessionRepository.revokeById(UUID.fromString(sid))
        }
    }

    override suspend fun revokeSession(sessionId: String) {
        val blob = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).get()
        deleteSessionKeys(sessionId)
        if (blob != null) {
            redissonClient.getSet<String>(userSessionsSetKey(blob.userId)).remove(sessionId)
        }
        try {
            userSessionRepository.revokeById(UUID.fromString(sessionId))
        } catch (e: Exception) {
            logger.warn("Failed to mark session $sessionId revoked in Postgres: ${e.message}")
        }
    }

    override suspend fun issueRefreshToken(sessionId: String): String {
        val token = UUID.randomUUID().toString()
        redissonClient.getBucket<String>(refreshKey(sessionId)).set(token, REFRESH_TOKEN_TTL)
        return token
    }

    override suspend fun validateAndRotateRefreshToken(sessionId: String, presentedToken: String): String? {
        val currentBucket = redissonClient.getBucket<String>(refreshKey(sessionId))
        val current = currentBucket.get()

        if (current != null && current == presentedToken) {
            val rotated = UUID.randomUUID().toString()
            currentBucket.set(rotated, REFRESH_TOKEN_TTL)
            redissonClient.getBucket<String>(previousRefreshKey(sessionId)).set(current, GRACE_PERIOD_TTL)
            touchLastActive(sessionId)
            return rotated
        }

        val previous = redissonClient.getBucket<String>(previousRefreshKey(sessionId)).get()
        if (previous != null && previous == presentedToken && current != null) {
            return current
        }

        // Redis-cold fallback: confirm the session is still valid in Postgres before refusing.
        val dbSession = userSessionRepository.findActiveById(UUID.fromString(sessionId))
        if (dbSession != null && !dbSession.isRevoked) {
            val rotated = UUID.randomUUID().toString()
            currentBucket.set(rotated, REFRESH_TOKEN_TTL)
            return rotated
        }

        return null
    }

    override suspend fun getUserIdForSession(sessionId: String): String? {
        val blob = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).get()
        if (blob != null) return blob.userId

        return userSessionRepository.findActiveById(UUID.fromString(sessionId))?.userId?.toString()
    }

    private suspend fun touchLastActive(sessionId: String) {
        val bucket = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec)
        val blob = bucket.get() ?: return
        bucket.set(blob.copy(lastActiveAt = OffsetDateTime.now().toString()), SESSION_TTL)
        try {
            userSessionRepository.touchLastActive(UUID.fromString(sessionId))
        } catch (e: Exception) {
            logger.warn("Failed to touch last_active_at for session $sessionId: ${e.message}")
        }
    }

    private fun deleteSessionKeys(sessionId: String) {
        redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).delete()
        redissonClient.getBucket<String>(refreshKey(sessionId)).delete()
        redissonClient.getBucket<String>(previousRefreshKey(sessionId)).delete()
    }

    private fun sessionKey(sessionId: String) = "user_session:$sessionId"
    private fun refreshKey(sessionId: String) = "refresh_token:$sessionId"
    private fun previousRefreshKey(sessionId: String) = "refresh_token:$sessionId:previous"
    private fun userSessionsSetKey(userId: String) = "user_sessions_set:$userId"

    companion object {
        private val SESSION_TTL: Duration = Duration.ofHours(24)
        private val REFRESH_TOKEN_TTL: Duration = Duration.ofDays(7)
        private val GRACE_PERIOD_TTL: Duration = Duration.ofSeconds(30)
    }
}

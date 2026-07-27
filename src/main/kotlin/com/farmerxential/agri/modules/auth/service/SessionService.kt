package com.farmerxential.agri.modules.auth.service

import com.farmerxential.agri.modules.auth.dto.response.UserSessionInfo
import com.fasterxml.jackson.databind.ObjectMapper
import org.redisson.api.RedissonClient
import org.redisson.api.options.KeysScanOptions
import org.redisson.client.codec.Codec
import org.redisson.codec.TypedJsonJacksonCodec
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.util.UUID

interface SessionService {
    suspend fun createSession(userId: String, session: UserSessionInfo)
    suspend fun getSession(userId: String): UserSessionInfo?
    suspend fun revokeSession(userId: String): Boolean
    suspend fun getActiveSessions(): List<UserSessionInfo>
    suspend fun getOnlineUserIds(): List<String>
    suspend fun issueRefreshToken(userId: String): String
    suspend fun validateAndRotateRefreshToken(userId: String, presentedToken: String): String?
}

@Service
class SessionServiceImpl(
    private val redissonClient: RedissonClient,
    objectMapper: ObjectMapper
) : SessionService {

    private val sessionCodec: Codec = TypedJsonJacksonCodec(UserSessionInfo::class.java, objectMapper)
    private val logger = LoggerFactory.getLogger(SessionServiceImpl::class.java)

    override suspend fun createSession(userId: String, session: UserSessionInfo) {
        val bucket = redissonClient.getBucket<UserSessionInfo>("session:$userId", sessionCodec)
        bucket.set(session, Duration.ofHours(24))
    }

    override suspend fun getSession(userId: String): UserSessionInfo? {
        val bucket = redissonClient.getBucket<UserSessionInfo>("session:$userId", sessionCodec)
        return bucket.get()
    }

    override suspend fun revokeSession(userId: String): Boolean {
        val bucket = redissonClient.getBucket<UserSessionInfo>("session:$userId", sessionCodec)
        revokeRefreshToken(userId)
        return bucket.delete()
    }

    // Tolerates a single corrupt/incompatible entry (e.g. a stale session value written before a
    // codec change) without failing the whole admin view — logs and skips it instead.
    override suspend fun getActiveSessions(): List<UserSessionInfo> {
        return redissonClient.keys.getKeys(KeysScanOptions.defaults().pattern("session:*"))
            .mapNotNull { key ->
                try {
                    redissonClient.getBucket<UserSessionInfo>(key, sessionCodec).get()
                } catch (e: Exception) {
                    logger.warn("Skipping unreadable session entry for key '$key': ${e.message}")
                    null
                }
            }
    }

    override suspend fun getOnlineUserIds(): List<String> {
        return redissonClient.keys.getKeys(KeysScanOptions.defaults().pattern("online:*"))
            .mapNotNull { it.substringAfter("online:", "").ifBlank { null } }
            .distinct()
    }

    override suspend fun issueRefreshToken(userId: String): String {
        val token = UUID.randomUUID().toString()
        redissonClient.getBucket<String>(refreshKey(userId)).set(token, REFRESH_TOKEN_TTL)
        return token
    }

    /**
     * Validates a presented refresh token. Accepts either the current token, or (for a short
     * grace window) the immediately-previous one — covering a client retry racing a prior rotation.
     * On success, rotates and returns a new token; returns null if the token is stale/invalid.
     */
    override suspend fun validateAndRotateRefreshToken(userId: String, presentedToken: String): String? {
        val currentBucket = redissonClient.getBucket<String>(refreshKey(userId))
        val current = currentBucket.get()

        if (current != null && current == presentedToken) {
            val rotated = UUID.randomUUID().toString()
            currentBucket.set(rotated, REFRESH_TOKEN_TTL)
            redissonClient.getBucket<String>(previousRefreshKey(userId)).set(current, GRACE_PERIOD_TTL)
            return rotated
        }

        val previous = redissonClient.getBucket<String>(previousRefreshKey(userId)).get()
        if (previous != null && previous == presentedToken && current != null) {
            return current
        }

        return null
    }

    private suspend fun revokeRefreshToken(userId: String) {
        redissonClient.getBucket<String>(refreshKey(userId)).delete()
        redissonClient.getBucket<String>(previousRefreshKey(userId)).delete()
    }

    private fun refreshKey(userId: String) = "refresh:$userId"
    private fun previousRefreshKey(userId: String) = "refresh:$userId:previous"

    companion object {
        private val REFRESH_TOKEN_TTL: Duration = Duration.ofDays(7)
        private val GRACE_PERIOD_TTL: Duration = Duration.ofSeconds(30)
    }
}

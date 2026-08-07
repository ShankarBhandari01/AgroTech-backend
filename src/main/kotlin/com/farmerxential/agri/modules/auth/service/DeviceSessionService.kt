package com.farmerxential.agri.modules.auth.service

import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.infra.database.entity.UserSessionEntity
import com.farmerxential.agri.modules.auth.repository.UserSessionR2dbcRepository
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.redisson.api.RedissonClient
import org.redisson.api.options.KeysScanOptions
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
 * The single source of truth for sessions: per-sessionId blobs in Redis (`user_session:{id}`)
 * with a durable Postgres backup, supporting genuine multi-device tracking. This is now the ONLY
 * session store — the former parallel `SessionService` (a single Redis slot keyed by userId) and
 * its `/sessions/{userId}` self-service controller have been removed, and login no longer
 * double-writes. Both the self-service views (AuthController `/auth/sessions*`) and the admin-wide
 * views (AdminSessionController `/admin-dashboard/sessions`, `/online`) read from here.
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

    /**
     * (userId, tenantId) for a session. Logout has to be audited from the session rather than the
     * JWT: it is routinely called *after* the access token has expired, which is exactly when
     * AuditLogWebFilter cannot identify the caller and writes an unattributed row.
     */
    suspend fun getSessionOwner(sessionId: String): Pair<String, String>?

    /** Admin-wide view: every live device session across all users (backs GET /admin-dashboard/sessions). */
    suspend fun getAllActiveSessions(): List<DeviceSessionInfo>

    /** Admin force-logout: revoke every session belonging to a user (backs DELETE /admin-dashboard/sessions/{userId}). */
    suspend fun revokeAllSessionsForUser(userId: String)

    /** Online-presence user IDs (backs GET /admin-dashboard/online). */
    suspend fun getOnlineUserIds(): List<String>

    /** Record a live realtime connection (a WebSocket) for a user — makes them appear "online".
     *  connectionId is the WS session id, so multiple tabs are tracked independently. */
    fun markOnline(userId: String, connectionId: String)

    /** Drop one realtime connection; the user goes offline once their last connection is gone. */
    fun markOffline(userId: String, connectionId: String)
}

@Service
class DeviceSessionServiceImpl(
    private val redissonClient: RedissonClient,
    private val userSessionRepository: UserSessionR2dbcRepository,
    private val cacheProperties: CacheProperties,
    objectMapper: ObjectMapper
) : DeviceSessionService {

    private val sessionTtl: Duration get() = cacheProperties.userSession
    private val refreshTokenTtl: Duration get() = cacheProperties.refreshToken
    private val gracePeriodTtl: Duration get() = cacheProperties.gracePeriod

    private val blobCodec: Codec = TypedJsonJacksonCodec(DeviceSessionBlob::class.java, objectMapper)
    private val logger = LoggerFactory.getLogger(DeviceSessionServiceImpl::class.java)

    // Every method here talks to Redis through Redisson's BLOCKING (sync) API, and a suspend
    // function has no say in which thread it resumes on: anything upstream that awaits a Redisson
    // publisher — RateLimitingWebFilter does, on every request — hands the continuation to a
    // `redisson-netty-*` event-loop thread. Redisson then refuses its own sync calls there with
    // "Sync methods can't be invoked from async/rx/reactive listeners", which surfaced as a blanket
    // 500 on /admin-dashboard/sessions and /online. Dispatchers.IO moves the blocking work back to a
    // thread that is allowed to block. markOnline/markOffline are non-suspend and already hop to
    // boundedElastic at their call site in AppNotificationWebSocketHandler for the same reason.
    // ponytail: blocking calls on an IO pool, not truly reactive — port to redissonClient.reactive()
    // (as ReactiveRedisCache/RateLimitingWebFilter do) if session traffic ever makes the pool a cost.
    private suspend fun <T> onRedisThread(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    override suspend fun createSession(sessionId: String, userId: String, tenantId: String, userAgent: String, ipAddress: String): Unit = onRedisThread {
        val blob = DeviceSessionBlob(
            sessionId = sessionId,
            userId = userId,
            tenantId = tenantId,
            userAgent = userAgent,
            ipAddress = ipAddress,
            lastActiveAt = OffsetDateTime.now().toString()
        )
        redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).set(blob, sessionTtl)
        redissonClient.getBucket<String>(refreshKey(sessionId)).set(UUID.randomUUID().toString(), refreshTokenTtl)

        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        userSet.add(sessionId)
        userSet.expire(sessionTtl)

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

    override suspend fun getUserSessions(userId: String, currentSessionId: String?): List<DeviceSessionInfo> = onRedisThread {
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

        sessions.sortedWith(
            compareByDescending<DeviceSessionInfo> { it.isCurrent }.thenByDescending { it.lastActiveAt }
        )
    }

    override suspend fun revokeSessionForUser(userId: String, targetSessionId: String): Boolean = onRedisThread {
        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        if (!userSet.contains(targetSessionId)) return@onRedisThread false

        deleteSessionKeys(targetSessionId)
        userSet.remove(targetSessionId)
        userSessionRepository.revokeById(UUID.fromString(targetSessionId))
        true
    }

    override suspend fun revokeAllOtherSessions(userId: String, currentSessionId: String): Unit = onRedisThread {
        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        val sessionIds = userSet.readAll()
        for (sid in sessionIds) {
            if (sid == currentSessionId) continue
            deleteSessionKeys(sid)
            userSet.remove(sid)
            userSessionRepository.revokeById(UUID.fromString(sid))
        }
    }

    override suspend fun revokeSession(sessionId: String): Unit = onRedisThread {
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

    override suspend fun issueRefreshToken(sessionId: String): String = onRedisThread {
        val token = UUID.randomUUID().toString()
        redissonClient.getBucket<String>(refreshKey(sessionId)).set(token, REFRESH_TOKEN_TTL)
        token
    }

    override suspend fun validateAndRotateRefreshToken(sessionId: String, presentedToken: String): String? = onRedisThread {
        val currentBucket = redissonClient.getBucket<String>(refreshKey(sessionId))
        val current = currentBucket.get()

        if (current != null && current == presentedToken) {
            val rotated = UUID.randomUUID().toString()
            currentBucket.set(rotated, REFRESH_TOKEN_TTL)
            redissonClient.getBucket<String>(previousRefreshKey(sessionId)).set(current, GRACE_PERIOD_TTL)
            touchLastActive(sessionId)
            return@onRedisThread rotated
        }

        val previous = redissonClient.getBucket<String>(previousRefreshKey(sessionId)).get()
        if (previous != null && previous == presentedToken && current != null) {
            return@onRedisThread current
        }

        // Redis-cold fallback: confirm the session is still valid in Postgres before refusing.
        val dbSession = userSessionRepository.findActiveById(UUID.fromString(sessionId))
        if (dbSession != null && !dbSession.isRevoked) {
            val rotated = UUID.randomUUID().toString()
            currentBucket.set(rotated, REFRESH_TOKEN_TTL)
            return@onRedisThread rotated
        }

        null
    }

    override suspend fun getUserIdForSession(sessionId: String): String? = onRedisThread {
        val blob = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).get()
        if (blob != null) return@onRedisThread blob.userId

        userSessionRepository.findActiveById(UUID.fromString(sessionId))?.userId?.toString()
    }

    // Scans every live per-session blob. Tolerates a single unreadable/stale entry (e.g. a value
    // written under an older codec) by logging and skipping it, rather than failing the whole
    // admin view — same defensiveness the retired SessionService applied to its own scan.
    override suspend fun getSessionOwner(sessionId: String): Pair<String, String>? = onRedisThread {
        val blob = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).get()
        if (blob != null) return@onRedisThread blob.userId to blob.tenantId

        // Redis-cold fallback, same as getUserIdForSession.
        val row = userSessionRepository.findActiveById(UUID.fromString(sessionId))
        row?.let { it.userId.toString() to it.tenantId.toString() }
    }

    override suspend fun getAllActiveSessions(): List<DeviceSessionInfo> = onRedisThread {
        redissonClient.keys.getKeys(KeysScanOptions.defaults().pattern("user_session:*"))
            .mapNotNull { key ->
                try {
                    redissonClient.getBucket<DeviceSessionBlob>(key, blobCodec).get()
                } catch (e: Exception) {
                    logger.warn("Skipping unreadable session entry for key '$key': ${e.message}")
                    null
                }
            }
            .map { blob ->
                DeviceSessionInfo(
                    sessionId = blob.sessionId,
                    userId = blob.userId,
                    tenantId = blob.tenantId,
                    userAgent = blob.userAgent,
                    ipAddress = blob.ipAddress,
                    lastActiveAt = blob.lastActiveAt,
                    isCurrent = false
                )
            }
            .sortedByDescending { it.lastActiveAt }
    }

    override suspend fun revokeAllSessionsForUser(userId: String): Unit = onRedisThread {
        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        for (sid in userSet.readAll()) {
            deleteSessionKeys(sid)
            userSet.remove(sid)
            try {
                userSessionRepository.revokeById(UUID.fromString(sid))
            } catch (e: Exception) {
                logger.warn("Failed to mark session $sid revoked in Postgres: ${e.message}")
            }
        }
    }

    override suspend fun getOnlineUserIds(): List<String> = onRedisThread {
        redissonClient.keys.getKeys(KeysScanOptions.defaults().pattern("online:*"))
            .mapNotNull { it.substringAfter("online:", "").ifBlank { null } }
            .distinct()
    }

    private suspend fun touchLastActive(sessionId: String): Unit = onRedisThread {
        val bucket = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec)
        val blob = bucket.get() ?: return@onRedisThread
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

    override fun markOnline(userId: String, connectionId: String) {
        // A per-user set of live connection ids: adding is idempotent, and the key vanishes on its own
        // once the set empties (Redis deletes empty collections), so getOnlineUserIds sees only users
        // with at least one open connection. The TTL is a safety net for a missed disconnect.
        val set = redissonClient.getSet<String>(onlineKey(userId))
        set.add(connectionId)
        set.expire(SESSION_TTL)
    }

    override fun markOffline(userId: String, connectionId: String) {
        redissonClient.getSet<String>(onlineKey(userId)).remove(connectionId)
    }

    private fun onlineKey(userId: String) = "online:$userId"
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

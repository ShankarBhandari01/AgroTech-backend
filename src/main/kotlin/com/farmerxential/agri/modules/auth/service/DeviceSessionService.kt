package com.farmerxential.agri.modules.auth.service

import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.infra.database.entity.UserSessionEntity
import com.farmerxential.agri.modules.auth.repository.UserSessionR2dbcRepository
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.toList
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

/**
 * One row of the admin "Online" tab. [deviceCount] is live WebSocket connections (tabs), which is
 * why it can exceed the number of device sessions.
 */
data class OnlineUserInfo(
    val userId: String,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val roles: List<String>,
    val deviceCount: Int,
    val lastActiveAt: String?,
    val ipAddress: String?,
    val userAgent: String?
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
     * The tenant's inactivity window in millis, for callers that must not outlive it — chiefly the
     * access token, which is stateless and would otherwise keep working after the session lapsed.
     */
    suspend fun sessionTimeoutMillis(tenantId: String): Long

    /**
     * (userId, tenantId) for a session. Logout has to be audited from the session rather than the
     * JWT: it is routinely called *after* the access token has expired, which is exactly when
     * AuditLogWebFilter cannot identify the caller and writes an unattributed row.
     */
    suspend fun getSessionOwner(sessionId: String): Pair<String, String>?

    /** Admin-wide view: every live device session in ONE tenant (backs GET /admin-dashboard/sessions). */
    suspend fun getAllActiveSessions(tenantId: String): List<DeviceSessionInfo>

    /** Admin force-logout: revoke every session belonging to a user (backs DELETE /admin-dashboard/sessions/{userId}). */
    suspend fun revokeAllSessionsForUser(userId: String)

    /** Online-presence user IDs for ONE tenant (backs GET /admin-dashboard/online). */
    suspend fun getOnlineUserIds(tenantId: String): List<String>

    /** Enriched presence list for the admin "Online" tab: who is connected right now, with the
     *  identity and device detail a bare id list cannot provide. */
    suspend fun getOnlineUsers(tenantId: String): List<OnlineUserInfo>

    /** Record a live realtime connection (a WebSocket) for a user — makes them appear "online".
     *  connectionId is the WS session id, so multiple tabs are tracked independently.
     *
     *  Also serves as the heartbeat: calling it again on an open connection refreshes the key's
     *  short TTL. Presence therefore expires on its own if the client stops pinging, which is what
     *  makes "online" mean now rather than "connected at some point today". */
    fun markOnline(tenantId: String, userId: String, connectionId: String)

    /** Drop one realtime connection; the user goes offline once their last connection is gone. */
    fun markOffline(tenantId: String, userId: String, connectionId: String)
}

@Service
class DeviceSessionServiceImpl(
    private val redissonClient: RedissonClient,
    private val userSessionRepository: UserSessionR2dbcRepository,
    private val cacheProperties: CacheProperties,
    private val userRepository: com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort,
    private val roleRepository: com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort,
    private val tenantSettingsRepository: com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort,
    private val tenantResolver: com.farmerxential.agri.core.utils.TenantResolver,
    objectMapper: ObjectMapper
) : DeviceSessionService {

    /** Fallback only — used when a tenant has no settings row yet, or the lookup fails. */
    private val sessionTtl: Duration get() = cacheProperties.userSession

    /**
     * How long a session survives without activity, from the tenant's own
     * `sessionTimeoutMins` setting ("automatically log out inactive users after this many minutes").
     *
     * This is what makes that setting mean something: it was stored and editable but nothing read
     * it, so every session used the global 24h regardless of what an admin chose.
     *
     * It is an INACTIVITY window rather than a hard cap, but the sliding happens on REFRESH-token
     * rotation ([touchLastActive]), not on every request — verified: an authenticated call to
     * /auth/me leaves the TTL counting down. That is why the access token is bounded by this same
     * window at issue time: an active client refreshes within it and slides the window, while an
     * idle one simply expires.
     *
     * Never throws: a settings lookup failing must not stop someone signing in, so the configured
     * default stands in.
     */
    override suspend fun sessionTimeoutMillis(tenantId: String): Long = sessionTtlFor(tenantId).toMillis()

    private suspend fun sessionTtlFor(tenantId: String): Duration = runCatching {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return@runCatching sessionTtl
        val mins = tenantSettingsRepository.findByTenantId(tenantUuid)?.sessionTimeoutMins
            ?: return@runCatching sessionTtl
        // Guard the extremes: a 0 would expire the session before the response reached the client,
        // and the UI already bounds input to 5..1440. A hostile or legacy value must not be able to
        // lock a whole tenant out.
        Duration.ofMinutes(mins.coerceIn(MIN_SESSION_MINUTES, MAX_SESSION_MINUTES).toLong())
    }.getOrElse { sessionTtl }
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
        val ttl = sessionTtlFor(tenantId)
        redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec).set(blob, ttl)
        redissonClient.getBucket<String>(refreshKey(sessionId)).set(UUID.randomUUID().toString(), refreshTokenTtl)

        val userSet = redissonClient.getSet<String>(userSessionsSetKey(userId))
        userSet.add(sessionId)
        // The set must outlive the individual sessions it indexes, or a still-valid session becomes
        // unreachable from the user's session list.
        userSet.expire(maxOf(ttl, refreshTokenTtl))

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
                    // Same window as the Redis key, so the durable row does not outlive (or
                    // undercut) the session it mirrors.
                    expiresAt = OffsetDateTime.now().plus(ttl)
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

    override suspend fun getAllActiveSessions(tenantId: String): List<DeviceSessionInfo> = onRedisThread {
        redissonClient.keys.getKeys(KeysScanOptions.defaults().pattern("user_session:*"))
            .mapNotNull { key ->
                try {
                    redissonClient.getBucket<DeviceSessionBlob>(key, blobCodec).get()
                } catch (e: Exception) {
                    logger.warn("Skipping unreadable session entry for key '$key': ${e.message}")
                    null
                }
            }
            // Tenant scoping: the key namespace is global, so without this an admin in one tenant
            // sees every other tenant's live sessions. The blob already carries the tenant.
            .filter { blob -> blob.tenantId == tenantId }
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

    override suspend fun getOnlineUserIds(tenantId: String): List<String> = onRedisThread {
        // Keys are online:{tenantId}:{userId}, so the scan itself does the tenant scoping.
        val prefix = "online:$tenantId:"
        redissonClient.keys.getKeys(KeysScanOptions.defaults().pattern("$prefix*"))
            .mapNotNull { it.substringAfter(prefix, "").ifBlank { null } }
            .distinct()
    }

    override suspend fun getOnlineUsers(tenantId: String): List<OnlineUserInfo> {
        val onlineIds = getOnlineUserIds(tenantId)
        if (onlineIds.isEmpty()) return emptyList()

        // How many live WS connections each user holds, read once per user.
        val connectionCounts = onRedisThread {
            onlineIds.associateWith { redissonClient.getSet<String>(onlineKey(tenantId, it)).size }
        }

        // Newest device session per user supplies ip/device/last-active. Presence and sessions are
        // independent stores, so a user can be online with no session blob (Redis evicted) — those
        // fields are simply null rather than dropping the row.
        val latestSession = getAllActiveSessions(tenantId)
            .groupBy { it.userId }
            .mapValues { (_, sessions) -> sessions.maxByOrNull { it.lastActiveAt } }

        val uuids = onlineIds.mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }
        val users = userRepository.findAllById(uuids).toList().associateBy { it.id }
        val rolesByUser = roleRepository.findRoleNamesByUserIds(uuids).toList()
            .groupBy({ it.first }, { it.second })

        return onlineIds.mapNotNull { id ->
            val uuid = runCatching { UUID.fromString(id) }.getOrNull() ?: return@mapNotNull null
            // A presence key with no user row means the account was deleted while connected.
            val user = users[uuid] ?: return@mapNotNull null
            val session = latestSession[id]
            OnlineUserInfo(
                userId = id,
                firstName = user.firstName,
                lastName = user.lastName,
                email = user.email,
                roles = rolesByUser[uuid].orEmpty(),
                deviceCount = connectionCounts[id] ?: 0,
                lastActiveAt = session?.lastActiveAt,
                ipAddress = session?.ipAddress,
                userAgent = session?.userAgent
            )
        }.sortedBy { "${it.firstName} ${it.lastName}" }
    }

    private suspend fun touchLastActive(sessionId: String): Unit = onRedisThread {
        val bucket = redissonClient.getBucket<DeviceSessionBlob>(sessionKey(sessionId), blobCodec)
        val blob = bucket.get() ?: return@onRedisThread
        // Re-applying the tenant's own window on every touch is what makes this an INACTIVITY
        // timeout rather than a fixed cap. It also replaces a hardcoded 24h that silently
        // disagreed with the TTL createSession used.
        bucket.set(blob.copy(lastActiveAt = OffsetDateTime.now().toString()), sessionTtlFor(blob.tenantId))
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

    override fun markOnline(tenantId: String, userId: String, connectionId: String) {
        // A per-user set of live connection ids: adding is idempotent, and the key vanishes on its own
        // once the set empties (Redis deletes empty collections), so getOnlineUserIds sees only users
        // with at least one open connection.
        //
        // PRESENCE_TTL is deliberately short and re-applied by the WebSocket heartbeat on every ping.
        // It used to be 24h "as a safety net", which meant a laptop closing its lid left the user
        // showing as online for the rest of the day — fine for a dot, a lie for a list.
        val set = redissonClient.getSet<String>(onlineKey(tenantId, userId))
        set.add(connectionId)
        set.expire(PRESENCE_TTL)
    }

    override fun markOffline(tenantId: String, userId: String, connectionId: String) {
        redissonClient.getSet<String>(onlineKey(tenantId, userId)).remove(connectionId)
    }

    private fun onlineKey(tenantId: String, userId: String) = "online:$tenantId:$userId"
    private fun sessionKey(sessionId: String) = "user_session:$sessionId"
    private fun refreshKey(sessionId: String) = "refresh_token:$sessionId"
    private fun previousRefreshKey(sessionId: String) = "refresh_token:$sessionId:previous"
    private fun userSessionsSetKey(userId: String) = "user_sessions_set:$userId"

    companion object {
        /** Must exceed the WebSocket heartbeat interval with room for missed pings — see
         *  AppNotificationWebSocketHandler.PRESENCE_HEARTBEAT. 90s tolerates two dropped pings. */
        val PRESENCE_TTL: Duration = Duration.ofSeconds(90)
        // Bounds on the tenant-configurable inactivity window. 0 would expire a session before
        // the login response reached the client; the upper bound is a day, matching the UI's own
        // max, so no setting can turn "inactivity timeout" into "never".
        private const val MIN_SESSION_MINUTES = 5
        private const val MAX_SESSION_MINUTES = 1440
        private val REFRESH_TOKEN_TTL: Duration = Duration.ofDays(7)
        private val GRACE_PERIOD_TTL: Duration = Duration.ofSeconds(30)
    }
}

package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.contracts.identity.UserPresence

/**
 * The single source of truth for sessions: per-sessionId blobs in Redis (`user_session:{id}`)
 * with a durable Postgres backup, supporting genuine multi-device tracking. This is now the ONLY
 * session store — the former parallel `SessionService` (a single Redis slot keyed by userId) and
 * its `/sessions/{userId}` self-service controller have been removed, and login no longer
 * double-writes. Both the self-service views (AuthController `/auth/sessions*`) and the admin-wide
 * views (AdminSessionController `/admin-dashboard/sessions`, `/online`) read from here.
 */
interface DeviceSessionService : UserPresence {
    /**
     * [userAgent] and [ipAddress] are nullable because they genuinely may not be known, and the
     * columns behind them have always been nullable. They previously arrived as the strings
     * "Unknown Device" and "Unknown IP", which stored a specific untrue value where the honest
     * answer was "not recorded".
     */
    suspend fun createSession(sessionId: String, userId: String, tenantId: String, userAgent: String?, ipAddress: String?)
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

    /** Drop one realtime connection; the user goes offline once their last connection is gone. */
}

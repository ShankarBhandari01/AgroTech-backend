package com.farmerxential.agri.modules.notifications.data.repository

import com.farmerxential.agri.modules.notifications.data.entity.NotificationEntity
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
interface NotificationR2dbcRepository : CoroutineCrudRepository<NotificationEntity, UUID> {

    /**
     * ON CONFLICT DO NOTHING rather than a check-then-insert: two dispatches racing for the same
     * (user, dedupe_key) is exactly the interleaving a SELECT-then-INSERT loses.
     */
    @Modifying
    @Query(
        """
        INSERT INTO notifications
            (id, tenant_id, user_id, event_type, severity, title, body, link, payload, created_at, dedupe_key)
        VALUES
            (:id, :tenantId, :userId, :eventType, :severity, :title, :body, :link, :payload, :createdAt, :dedupeKey)
        ON CONFLICT (user_id, dedupe_key) DO NOTHING
        """
    )
    suspend fun insertIfAbsent(
        id: UUID, tenantId: UUID, userId: UUID, eventType: String, severity: String,
        title: String, body: String, link: String?, payload: Json?,
        createdAt: OffsetDateTime, dedupeKey: String
    ): Long

    @Modifying
    @Query("UPDATE notifications SET read_at = now() WHERE id = :id AND user_id = :userId AND read_at IS NULL")
    suspend fun markRead(id: UUID, userId: UUID): Long

    @Modifying
    @Query("UPDATE notifications SET read_at = now() WHERE user_id = :userId AND read_at IS NULL")
    suspend fun markAllRead(userId: UUID): Long

    @Modifying
    @Query("DELETE FROM notifications WHERE id = :id AND user_id = :userId")
    suspend fun deleteOwned(id: UUID, userId: UUID): Long

    @Modifying
    @Query("DELETE FROM notifications WHERE created_at < :cutoff")
    suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long

    /**
     * Two static queries rather than one carrying an `:unreadOnly` flag, because V39's unread
     * index is PARTIAL (`WHERE read_at IS NULL`). Postgres uses a partial index only when it can
     * prove the index predicate from the query text at plan time, and a bound parameter is not
     * known then — so `(:unreadOnly = false OR read_at IS NULL)` would compile, run, and quietly
     * fall back to the full index on the query the notification badge makes most often.
     *
     * `id` breaks the ORDER BY tie so the same page is the same page on every request.
     */
    @Query(
        """
        SELECT * FROM notifications
         WHERE user_id = :userId
         ORDER BY created_at DESC, id
         LIMIT :limit OFFSET :offset
        """
    )
    fun findPage(userId: UUID, limit: Int, offset: Int): Flow<NotificationEntity>

    @Query(
        """
        SELECT * FROM notifications
         WHERE user_id = :userId AND read_at IS NULL
         ORDER BY created_at DESC, id
         LIMIT :limit OFFSET :offset
        """
    )
    fun findUnreadPage(userId: UUID, limit: Int, offset: Int): Flow<NotificationEntity>

    @Query("SELECT COUNT(*) FROM notifications WHERE user_id = :userId")
    suspend fun countAll(userId: UUID): Long

    @Query("SELECT COUNT(*) FROM notifications WHERE user_id = :userId AND read_at IS NULL")
    suspend fun countUnread(userId: UUID): Long

    suspend fun findByIdAndUserId(id: UUID, userId: UUID): NotificationEntity?
}

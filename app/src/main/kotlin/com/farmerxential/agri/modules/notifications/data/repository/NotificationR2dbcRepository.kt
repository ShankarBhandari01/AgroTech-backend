package com.farmerxential.agri.modules.notifications.data.repository

import com.farmerxential.agri.modules.notifications.data.entity.NotificationEntity
import io.r2dbc.postgresql.codec.Json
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

    suspend fun findByIdAndUserId(id: UUID, userId: UUID): NotificationEntity?
}

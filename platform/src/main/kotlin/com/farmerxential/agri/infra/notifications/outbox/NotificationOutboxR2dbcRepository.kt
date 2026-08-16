package com.farmerxential.agri.infra.notifications.outbox

import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
interface NotificationOutboxR2dbcRepository : CoroutineCrudRepository<NotificationOutboxEntity, UUID> {

    /**
     * Insert-if-absent. The UNIQUE (dedupe_key, channel) makes a double-submitted "create user"
     * idempotent in the database rather than in a check-then-act race in application code — two
     * concurrent requests both see "no existing row" and both insert, and only the constraint can
     * settle it.
     *
     * Returns 0 when the row already existed, which the caller reads as "somebody else owns this
     * notification" rather than as a failure.
     */
    @Modifying
    @Query(
        """
        INSERT INTO notification_outbox
            (id, tenant_id, user_id, event_type, channel, destination, subject, from_name, reply_to, body, payload,
             status, attempts, next_attempt_at, last_error, dedupe_key)
        VALUES
            (:id, :tenantId, :userId, :eventType, :channel, :destination, :subject, :fromName, :replyTo, :body,
             CAST(:payload AS JSONB), :status, 0, now(), :lastError, :dedupeKey)
        ON CONFLICT (dedupe_key, channel) DO NOTHING
        """
    )
    suspend fun insertIfAbsent(
        id: UUID,
        tenantId: UUID,
        userId: UUID?,
        eventType: String,
        channel: String,
        destination: String?,
        subject: String?,
        fromName: String?,
        replyTo: String?,
        body: String,
        payload: String?,
        status: String,
        lastError: String?,
        dedupeKey: String
    ): Long

    /**
     * PENDING -> SENDING, but only for the caller that wins the race. The `WHERE status = 'PENDING'`
     * is the lock: the inline attempt and the sweeper can both target the same row, and exactly one
     * of them gets a non-zero result and therefore the right to send.
     */
    @Modifying
    @Query(
        """
        UPDATE notification_outbox
           SET status = 'SENDING', updated_at = now()
         WHERE id = :id AND status = 'PENDING'
        """
    )
    suspend fun claim(id: UUID): Long

    @Modifying
    @Query(
        """
        UPDATE notification_outbox
           SET status = 'SENT', provider_message_id = :providerMessageId,
               attempts = attempts + 1, last_error = NULL, updated_at = now()
         WHERE id = :id
        """
    )
    suspend fun markSent(id: UUID, providerMessageId: String?): Long

    /** Back to PENDING with a later next_attempt_at — the retry schedule lives in the row. */
    @Modifying
    @Query(
        """
        UPDATE notification_outbox
           SET status = 'PENDING', attempts = attempts + 1, next_attempt_at = :nextAttemptAt,
               last_error = :error, updated_at = now()
         WHERE id = :id
        """
    )
    suspend fun markRetry(id: UUID, nextAttemptAt: OffsetDateTime, error: String): Long

    @Modifying
    @Query(
        """
        UPDATE notification_outbox
           SET status = 'FAILED', attempts = attempts + 1, last_error = :error, updated_at = now()
         WHERE id = :id
        """
    )
    suspend fun markFailed(id: UUID, error: String): Long

    /** Due work, oldest first. Bounded so one sweep cannot monopolise the connection pool. */
    @Query(
        """
        SELECT * FROM notification_outbox
         WHERE status = 'PENDING' AND next_attempt_at <= now()
         ORDER BY next_attempt_at
         LIMIT :limit
        """
    )
    fun findDue(limit: Int): Flow<NotificationOutboxEntity>

    /**
     * Rows stuck in SENDING are the ambiguous ones: the process died after calling the provider but
     * before recording the outcome. They are returned to PENDING and retried, accepting a possible
     * duplicate — a duplicate invite is confusing, a never-sent invite is a person who cannot work.
     */
    @Modifying
    @Query(
        """
        UPDATE notification_outbox
           SET status = 'PENDING', updated_at = now()
         WHERE status = 'SENDING' AND updated_at < :stuckBefore
        """
    )
    suspend fun reclaimStuck(stuckBefore: OffsetDateTime): Long

    /**
     * Retention. A SENT row has served its purpose, and an unsent UserInvited body contains a live
     * activation link — neither should sit in the table indefinitely.
     */
    @Modifying
    @Query("DELETE FROM notification_outbox WHERE status = 'SENT' AND updated_at < :before")
    suspend fun deleteSentBefore(before: OffsetDateTime): Long

    @Modifying
    @Query("DELETE FROM notification_outbox WHERE status = 'FAILED' AND updated_at < :before")
    suspend fun deleteFailedBefore(before: OffsetDateTime): Long

    /** Backs the admin "what failed?" view. */
    @Query(
        """
        SELECT * FROM notification_outbox
         WHERE tenant_id = :tenantId AND (:status IS NULL OR status = :status)
         ORDER BY created_at DESC
         LIMIT :limit OFFSET :offset
        """
    )
    fun findByTenant(tenantId: UUID, status: String?, limit: Int, offset: Int): Flow<NotificationOutboxEntity>

    @Query("SELECT count(*) FROM notification_outbox WHERE tenant_id = :tenantId AND (:status IS NULL OR status = :status)")
    suspend fun countByTenant(tenantId: UUID, status: String?): Long

    /** Live rows for one notification, so the API can report what actually happened to an invite. */
    @Query("SELECT * FROM notification_outbox WHERE dedupe_key = :dedupeKey")
    fun findByDedupeKey(dedupeKey: String): Flow<NotificationOutboxEntity>
}

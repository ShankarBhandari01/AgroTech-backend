package com.farmerxential.agri.infra.scheduled

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.runBlocking
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxR2dbcRepository
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxService
import com.farmerxential.agri.core.security.TenantContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.OffsetDateTime

/**
 * The consumer. There is deliberately no queue: a Redis queue would add a second durability story
 * on a store that runs RDB-only in production, for a table that is already in the same transaction
 * as the row the notification is about.
 *
 * Delivery is attempted inline at dispatch, so the common case is sub-second and the API can report
 * the real outcome. This is the safety net for everything that did not resolve there — the process
 * died, the provider was down, a backoff is pending.
 *
 * That is also why there is no wake signal here, and why adding one would not help. A Redis topic
 * or LISTEN/NOTIFY that swept on insert sounds like the obvious fix for "up to fifteen seconds
 * late", but nothing waits fifteen seconds: a send that succeeds never reaches this sweep at all.
 * What does reach it is a provider that was down, a process that died, or a pending backoff — and
 * for the backoff, waking early is not a fix. It defeats the 30s/1m/2m spacing that exists to stop
 * hammering a provider which has just failed.
 */
@Component
class NotificationOutboxSweeper(
    private val repository: NotificationOutboxR2dbcRepository,
    private val outboxService: NotificationOutboxService,
    @Value("\${notifications.enabled:false}") private val enabled: Boolean
) {
    private val logger = LoggerFactory.getLogger(NotificationOutboxSweeper::class.java)

    /**
     * Every 15 seconds. Latency-bound above roughly 1 message/second sustained; the upgrade at that
     * point is LISTEN/NOTIFY, which is additive and needs no redesign.
     */
    @Scheduled(fixedDelayString = "\${notifications.sweep-interval-ms:15000}")
    fun sweep() {
        if (!enabled) return
        runBlocking {
            runCatching {
              TenantContext.withPlatformScope {
                // Before claiming new work: return rows whose sender died mid-flight. Doing this
                // first means one pass handles them rather than leaving them a cycle behind.
                val reclaimed = repository.reclaimStuck(OffsetDateTime.now().minusMinutes(STUCK_AFTER_MINUTES))
                if (reclaimed > 0) logger.warn("Reclaimed {} notification(s) stuck in SENDING", reclaimed)

                val due = repository.findDue(BATCH_SIZE).toList()
                if (due.isEmpty()) return@withPlatformScope

                // Concurrent, bounded. Safe because `claim` is an atomic compare-and-set
                // (UPDATE ... WHERE id = ? AND status = 'PENDING', returning the affected count):
                // exactly one worker can win a row, on this instance or any other. That property
                // was always there; this just stops leaving it unused.
                //
                // Bounded against the R2DBC pool (max-size 50, shared with every request), not
                // against the batch size. Eight senders is a batch of 50 in roughly seven rounds
                // instead of fifty, while never holding more than eight of those connections.
                val permits = Semaphore(SEND_CONCURRENCY)
                val sent = coroutineScope {
                    due.map { row ->
                        async { if (permits.withPermit { outboxService.attempt(row) }) 1 else 0 }
                    }.awaitAll().sum()
                }
                logger.info("Notification sweep: {} due, {} sent", due.size, sent)
              }
            }.onFailure { logger.error("Notification sweep failed: ${it.message}", it) }
        }
    }

    /**
     * Retention. A SENT row has done its job, and an unsent UserInvited body holds a live activation
     * link — the token outlives its usefulness by 72 hours at most, so neither needs keeping longer.
     * FAILED rows are kept longer than SENT because they are the ones an admin may still be asking
     * about.
     */
    @Scheduled(cron = "\${notifications.retention-cron:0 30 3 * * *}")
    fun purge() {
        runBlocking {
            runCatching {
              TenantContext.withPlatformScope {
                val sent = repository.deleteSentBefore(OffsetDateTime.now().minusDays(SENT_RETENTION_DAYS))
                val failed = repository.deleteFailedBefore(OffsetDateTime.now().minusDays(FAILED_RETENTION_DAYS))
                if (sent + failed > 0) logger.info("Notification purge: {} sent, {} failed rows removed", sent, failed)
              }
            }.onFailure { logger.error("Notification purge failed: ${it.message}", it) }
        }
    }

    private companion object {
        const val BATCH_SIZE = 50

        /**
         * Bounded against the R2DBC pool (max-size 50), which every HTTP request also draws from —
         * not against BATCH_SIZE. A background job nobody is waiting on must not be able to starve
         * the request path, which is the constraint that made this sequential in the first place.
         */
        const val SEND_CONCURRENCY = 8
        const val STUCK_AFTER_MINUTES = 2L
        const val SENT_RETENTION_DAYS = 7L
        const val FAILED_RETENTION_DAYS = 30L
    }
}

package com.farmerxential.agri.infra.notifications.outbox

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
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

                var sent = 0
                // Sequential on purpose. Parallel sends would multiply concurrent provider calls and
                // R2DBC connections from a 50-connection pool shared with every request, to shave
                // milliseconds off a background job nobody is waiting on.
                for (row in due) if (outboxService.attempt(row)) sent++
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
        const val STUCK_AFTER_MINUTES = 2L
        const val SENT_RETENTION_DAYS = 7L
        const val FAILED_RETENTION_DAYS = 30L
    }
}

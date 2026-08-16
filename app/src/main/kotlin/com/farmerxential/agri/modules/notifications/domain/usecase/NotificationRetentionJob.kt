package com.farmerxential.agri.modules.notifications.domain.usecase

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.OffsetDateTime

/**
 * Ninety days, read or unread.
 *
 * Unread rows are purged too, deliberately. Keeping them forever means an abandoned account
 * accumulates rows nothing ever reclaims, and nobody is going to act on a ninety-day-old
 * notification they never opened.
 *
 * Runs under platform scope because finding old rows means reading across every tenant — the same
 * reason NotificationOutboxSweeper and MediaCleanupJob do.
 */
@Component
class NotificationRetentionJob(
    private val repository: NotificationRepositoryPort
) {
    private val logger = LoggerFactory.getLogger(NotificationRetentionJob::class.java)

    @Scheduled(cron = "\${notifications.inbox-retention-cron:0 45 3 * * *}")
    fun purge() {
        runBlocking {
            runCatching {
                TenantContext.withPlatformScope {
                    val removed = repository.purgeOlderThan(OffsetDateTime.now().minusDays(RETENTION_DAYS))
                    if (removed > 0) logger.info("Notification inbox purge: {} row(s) removed", removed)
                }
            }.onFailure { logger.error("Notification inbox purge failed: ${it.message}", it) }
        }
    }

    private companion object {
        const val RETENTION_DAYS = 90L
    }
}

package com.farmerxential.agri.modules.users.drafts.scheduled

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.idempotency.domain.port.IdempotencyKeyRepositoryPort
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * What registration leaves behind: drafts nobody finished (30 days from the last edit) and
 * idempotency keys nobody will retry against (24 hours).
 *
 * Deleting a draft row is the whole job for photos too — the files it referenced are collected by
 * MediaCleanupJob on its next hourly pass, because nothing renews their `retain_until` any more.
 *
 * Platform-scoped for the same reason as NotificationRetentionJob and MediaCleanupJob: finding
 * expired rows means reading across every tenant, which cannot be expressed as acting for one.
 *
 * No JobLock, unlike MediaCleanupJob and FieldRetentionJob. Those coordinate work that is not safe
 * to repeat — deleting files from a shared volume, and DDL on partitions. Two replicas racing on an
 * idempotent DELETE is simply one of them reporting zero rows, which is what NotificationRetentionJob
 * already relies on.
 *
 * 03:15 — after the 02:15 database backup, so a deleted draft is already captured, and clear of the
 * notification purges at 03:30 and 03:45 that share the scheduler pool and hold their thread with
 * runBlocking.
 */
@Component
class RegistrationRetentionJob(
    private val drafts: RegistrationDraftRepositoryPort,
    private val idempotencyKeys: IdempotencyKeyRepositoryPort
) {
    private val logger = LoggerFactory.getLogger(RegistrationRetentionJob::class.java)

    @Scheduled(cron = "\${registration.retention-cron:0 15 3 * * *}")
    fun purge() {
        runBlocking {
            // Separately guarded, so a night when one table is deadlocked or unreachable still
            // reclaims the other.
            runCatching {
                TenantContext.withPlatformScope {
                    val removed = drafts.purgeExpired()
                    if (removed > 0) logger.info("Registration draft purge: {} row(s) removed", removed)
                }
            }.onFailure { logger.error("Registration draft purge failed: ${it.message}", it) }

            runCatching {
                TenantContext.withPlatformScope {
                    val removed = idempotencyKeys.purgeExpired()
                    if (removed > 0) logger.info("Idempotency key purge: {} row(s) removed", removed)
                }
            }.onFailure { logger.error("Idempotency key purge failed: ${it.message}", it) }
        }
    }
}

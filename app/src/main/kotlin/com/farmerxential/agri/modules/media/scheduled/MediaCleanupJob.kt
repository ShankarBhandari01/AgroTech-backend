package com.farmerxential.agri.modules.media.scheduled

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.farmerxential.agri.core.security.TenantContext
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import com.farmerxential.agri.infra.storage.FileStoragePort
import com.farmerxential.agri.core.config.FileStorageProperties
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.infra.scheduled.JobLock

/**
 * Sweeps abandoned uploads: a file staged during a form the user never submitted stays un-promoted,
 * so past the staging TTL we delete both the row and the bytes. This is what makes upload-on-select
 * safe — orphans can't accumulate. Scheduling is enabled app-wide on AgriApplication.
 */
@Service
class MediaCleanupJob(
    private val mediaRepo: UploadedMediaRepositoryPort,
    private val storage: FileStoragePort,
    private val props: FileStorageProperties,
    private val jobLock: JobLock
) {
    private val logger = LoggerFactory.getLogger(MediaCleanupJob::class.java)

    @Scheduled(fixedRate = 3_600_000) // hourly
    fun sweepStaging() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
              // One instance only. Storage is a shared volume, so two replicas sweeping together
              // both delete the same key and the loser logs a failure for work that succeeded.
              jobLock.runExclusively(JOB_NAME) {
              // Abandoned uploads belong to whichever tenant made them; finding them at all means
              // reading across every tenant, which is the whole job.
              TenantContext.withPlatformScope {
                val cutoff = LocalDateTime.now().minusHours(props.stagingTtlHours)
                var swept = 0
                mediaRepo.findStagingOlderThan(cutoff).collect { record ->
                    storage.delete(record.storageKey)
                    mediaRepo.deleteById(record.storageKey)
                    swept++
                }
                if (swept > 0) {
                    logger.info("Swept {} abandoned staging upload(s) older than {}h", swept, props.stagingTtlHours)
                }
              }
              }
            } catch (e: Exception) {
                logger.warn("Media staging sweep failed: ${e.message}")
            }
        }
    }

    private companion object {
        const val JOB_NAME = "media-staging-sweep"
    }
}

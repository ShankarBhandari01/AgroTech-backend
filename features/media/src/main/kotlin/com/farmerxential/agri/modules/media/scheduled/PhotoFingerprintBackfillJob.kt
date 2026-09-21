package com.farmerxential.agri.modules.media.scheduled

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.infra.scheduled.JobLock
import com.farmerxential.agri.infra.storage.FileStoragePort
import com.farmerxential.agri.modules.media.domain.model.ImageFingerprint
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

/**
 * Fingerprints the photos that were uploaded before V53 existed.
 *
 * Without this the duplicate check is half blind for as long as the historical corpus matters: an
 * agent who reused a photograph last month is invisible until they reuse it again. The bytes are
 * still on disk — promotion moves them to permanent storage and nothing deletes them — so the
 * fingerprints are recoverable, they were simply never computed.
 *
 * A batch per run rather than one long pass: each row is a full image decode, and a backfill that
 * saturates the IO dispatcher for an hour would slow every upload happening at the same time. The
 * work list is a partial index that empties itself, so this quietly becomes a no-op query once the
 * corpus is done and costs nothing to leave running.
 */
@Service
class PhotoFingerprintBackfillJob(
    private val mediaRepo: UploadedMediaRepositoryPort,
    private val storage: FileStoragePort,
    private val jobLock: JobLock
) {
    private val logger = LoggerFactory.getLogger(PhotoFingerprintBackfillJob::class.java)

    @Scheduled(fixedRate = 600_000) // every 10 minutes
    fun backfill() {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                // One instance only. Two replicas would decode the same batch and race to write the
                // same values — harmless but a waste of the exact resource this job is careful with.
                jobLock.runExclusively(JOB_NAME) {
                    // Historical photos belong to whichever tenant uploaded them; finding them at
                    // all means reading across every tenant, which is the whole job.
                    TenantContext.withPlatformScope {
                        val batch = mediaRepo.findWithoutFingerprint(BATCH_SIZE).toList()
                        if (batch.isEmpty()) return@withPlatformScope

                        var done = 0
                        for (record in batch) {
                            val bytes = storage.read(record.storageKey)
                            if (bytes == null) {
                                // The row outlived its file. Stamping an empty digest would let it
                                // match every other missing file, so it is left alone and simply
                                // reappears in the work list — visible, rather than silently wrong.
                                logger.warn("Backfill: no bytes for {}, skipping", record.storageKey)
                                continue
                            }
                            // EXIF is not re-read here. It would be correct to do, and it doubles
                            // the per-row cost for tags no rule reads on historical rows — those
                            // photos are prior art for the duplicate scan, not candidates for a
                            // metadata verdict.
                            mediaRepo.recordFingerprint(
                                storageKey = record.storageKey,
                                sha256 = ImageFingerprint.sha256(bytes),
                                phash = ImageFingerprint.perceptual(bytes),
                                exif = null
                            )
                            done++
                        }
                        logger.info("Backfilled fingerprints for {} of {} photo(s)", done, batch.size)
                    }
                }
            }.onFailure { logger.error("Photo fingerprint backfill failed: ${it.message}", it) }
        }
    }

    private companion object {
        const val JOB_NAME = "photo-fingerprint-backfill"

        /** Each row is a full image decode. Small batches, often, beats one long pass. */
        const val BATCH_SIZE = 200
    }
}

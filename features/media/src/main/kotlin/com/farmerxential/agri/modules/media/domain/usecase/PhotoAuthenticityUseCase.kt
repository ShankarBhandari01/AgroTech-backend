package com.farmerxential.agri.modules.media.domain.usecase

import com.farmerxential.agri.contracts.field.WorkerTrail
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.modules.media.domain.model.ImageFingerprint
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticity
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticityReason
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID

/**
 * Decides whether a photo is worth a reviewer's attention, at the moment it is attached to a farmer.
 *
 * ## Why at promote and not at upload
 *
 * At upload the photo belongs to nobody. "The same image on two different farmers" needs the second
 * farmer to exist, and promote is where that becomes true. Uploading is also the wrong place to
 * accuse anyone: a worker who picks the wrong file and picks again would be flagged for the file
 * they discarded.
 *
 * ## What this deliberately does not do
 *
 * It does not reject. Every signal below has an innocent explanation that is ordinary in the field
 * — a shared work phone, a photo forwarded through a messaging app, a handset whose clock is wrong,
 * a stretch with no signal — and the cost of wrongly accusing a field worker of fraud is far higher
 * than the cost of a duplicate reaching a human who then looks at it. The verdict is written down
 * and shown to the reviewer who was already going to make a decision about this farmer.
 */
@Component
class PhotoAuthenticityUseCase(
    private val mediaRepo: UploadedMediaRepositoryPort,
    private val workerTrail: WorkerTrail,
    private val auditRecorder: AuditRecorder,
    private val objectMapper: ObjectMapper,
) {
    private val logger = LoggerFactory.getLogger(PhotoAuthenticityUseCase::class.java)

    /**
     * Checks [media], now attached to [entityId], and records the verdict against it.
     *
     * Best-effort: an authenticity check that throws must not fail the registration it was checking.
     * A farmer who cannot be registered because a duplicate scan timed out is a worse outcome than a
     * photo that goes unchecked, and the backfill can re-check it later.
     */
    suspend fun check(media: UploadedMedia, entityId: UUID) {
        runCatching { evaluate(media, entityId) }
            .onFailure { logger.warn("Authenticity check failed for ${media.storageKey}: ${it.message}", it) }
    }

    private suspend fun evaluate(media: UploadedMedia, entityId: UUID) {
        val sha = media.sha256
        if (sha == null) {
            // No fingerprint at all — the bytes did not decode at upload, or this row predates V53
            // and the backfill has not reached it. Nothing was compared, so nothing is claimed.
            mediaRepo.recordAuthenticity(media.storageKey, PhotoAuthenticity.UNKNOWN, emptyList())
            return
        }

        val reasons = buildList {
            addAll(duplicateReasons(media, sha, entityId))
            addAll(metadataReasons(media))
            addAll(locationReasons(media))
        }

        // A duplicate is a fact about two files and stands alone. The circumstantial signals need
        // company: any one of them fires on a large share of honest photos, and a verdict that
        // fires on a large share of honest photos is one reviewers learn to click past.
        val verdict = when {
            reasons.any { it.strong } -> PhotoAuthenticity.SUSPECT
            reasons.count { !it.strong } >= WEAK_SIGNALS_FOR_SUSPICION -> PhotoAuthenticity.SUSPECT
            else -> PhotoAuthenticity.CLEAN
        }

        mediaRepo.recordAuthenticity(media.storageKey, verdict, reasons)

        if (verdict == PhotoAuthenticity.SUSPECT) {
            // Written down as well as flagged. The flag is a prompt to a reviewer and is overwritten
            // by the next check; the audit row is the record that the system saw this, on this day,
            // and is what an investigation reads months later.
            runCatching {
                auditRecorder.recordChange(
                    entityType = "photo",
                    entityLabel = media.originalName ?: media.storageKey,
                    actionType = "FLAG",
                    resourceId = media.storageKey,
                    // `changes` is JSON text. auditDiff is the usual way to produce it, and it is
                    // the wrong tool here: this is not a before/after on an entity, it is a finding
                    // about one, so the shape is stated directly.
                    changes = objectMapper.writeValueAsString(
                        mapOf(
                            "verdict" to verdict.name,
                            "reasons" to reasons.map { it.name },
                            "entityId" to entityId.toString(),
                        )
                    ),
                )
            }.onFailure { logger.warn("Could not audit the photo flag for ${media.storageKey}: ${it.message}") }

            logger.info(
                "[PHOTO] {} flagged SUSPECT for entity {} — {}",
                media.storageKey, entityId, reasons.joinToString(", ") { it.name }
            )
        }
    }

    /** Phase one of the check: is this image already somebody else's? */
    private suspend fun duplicateReasons(
        media: UploadedMedia,
        sha: ByteArray,
        entityId: UUID
    ): List<PhotoAuthenticityReason> {
        if (mediaRepo.findExactMatches(media.tenantId, sha, entityId).isNotEmpty()) {
            // No point also asking whether it is perceptually similar to itself.
            return listOf(PhotoAuthenticityReason.DUPLICATE_EXACT)
        }

        val phash = media.phash ?: return emptyList()
        val near = mediaRepo.findPerceptualCandidates(media.tenantId, entityId)
            .any { candidate ->
                candidate.phash?.let { ImageFingerprint.hammingDistance(phash, it) <= NEAR_DUPLICATE_DISTANCE } == true
            }
        return if (near) listOf(PhotoAuthenticityReason.DUPLICATE_SIMILAR) else emptyList()
    }

    /**
     * Phase two: what the file says about itself.
     *
     * Every one of these is weak, and the weakest is the absence of metadata — Android and iOS strip
     * GPS without location permission, anything forwarded through a messaging app is re-encoded to
     * nothing, and a browser upload that resizes client-side arrives bare. Absence of EXIF is not
     * evidence of anything on its own, which is why it takes two of these to matter.
     */
    private fun metadataReasons(media: UploadedMedia): List<PhotoAuthenticityReason> {
        val exif = parseExif(media.exif)

        return buildList {
            val make = exif[EXIF_MAKE]?.takeIf { it.isNotBlank() }
            val model = exif[EXIF_MODEL]?.takeIf { it.isNotBlank() }
            if (make == null && model == null) add(PhotoAuthenticityReason.NO_CAMERA_METADATA)

            // Camera firmware writes this tag too, so the presence of Software is not itself
            // interesting — only a name that belongs to an editor is.
            val software = exif[EXIF_SOFTWARE]?.lowercase().orEmpty()
            if (EDITOR_SOFTWARE.any { it in software }) add(PhotoAuthenticityReason.EDITED)

            val takenAt = media.takenAt
            if (takenAt != null) {
                val now = LocalDateTime.now()
                // A generous margin: a handset clock adrift by minutes is common and means nothing.
                if (takenAt.isAfter(now.plusHours(FUTURE_TOLERANCE_HOURS))) {
                    add(PhotoAuthenticityReason.FUTURE_CAPTURE)
                }
                if (takenAt.isBefore(now.minusDays(STALE_CAPTURE_DAYS))) {
                    add(PhotoAuthenticityReason.STALE_CAPTURE)
                }
            }
        }
    }

    /**
     * Phase three: was the person who uploaded this anywhere near where it says it was taken?
     *
     * The strongest available answer to "fabricated from their desk", and still circumstantial: a
     * worker may carry a second handset, or share one. Null from the trail is UNKNOWN and produces
     * no reason at all — a worker who was off shift, out of signal, or whose fixes have aged past
     * the 90-day retention window has not done anything wrong.
     */
    private suspend fun locationReasons(media: UploadedMedia): List<PhotoAuthenticityReason> {
        val lat = media.exifLat ?: return emptyList()
        val lng = media.exifLng ?: return emptyList()
        val takenAt = media.takenAt ?: return emptyList()
        val uploader = media.createdBy ?: return emptyList()

        val distance = workerTrail.nearestFixDistanceMeters(
            tenantId = media.tenantId,
            userId = uploader,
            lat = lat,
            lng = lng,
            at = takenAt,
            window = TRAIL_WINDOW
        ) ?: return emptyList()

        return if (distance > TRAIL_MAX_DISTANCE_METERS) {
            listOf(PhotoAuthenticityReason.WORKER_ELSEWHERE)
        } else {
            emptyList()
        }
    }

    private fun parseExif(json: String?): Map<String, String> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching { objectMapper.readValue<Map<String, String>>(json) }.getOrDefault(emptyMap())
    }

    companion object {
        /** Tag names as MediaService writes them. */
        const val EXIF_MAKE = "Make"
        const val EXIF_MODEL = "Model"
        const val EXIF_SOFTWARE = "Software"

        /**
         * Hamming distance at which two 64-bit dHashes are "the same photograph". Six is the
         * conventional starting point and it is a THRESHOLD, not a constant of nature — this corpus
         * is farm plots and skies, which are more self-similar than photographs in general, so
         * expect to tune it downward against real flagged pairs rather than upward.
         */
        const val NEAR_DUPLICATE_DISTANCE = 6

        /** Two circumstantial signals, because one of them fires on plenty of honest photos. */
        const val WEAK_SIGNALS_FOR_SUSPICION = 2

        const val FUTURE_TOLERANCE_HOURS = 12L

        /** A photo of a farm taken more than a season before the registration wants explaining. */
        const val STALE_CAPTURE_DAYS = 120L

        /**
         * EXIF DATETIME_ORIGINAL is a local wall clock with no zone, so the comparison against a
         * UTC-stored trail is only as good as this window is wide. Six hours covers Nigeria's single
         * offset with room for a wrong handset clock.
         */
        val TRAIL_WINDOW: Duration = Duration.ofHours(6)

        /** Wider than any farm. This is meant to catch a different town, not a different field. */
        const val TRAIL_MAX_DISTANCE_METERS = 25_000.0

        private val EDITOR_SOFTWARE = listOf("photoshop", "gimp", "lightroom", "snapseed", "picsart", "canva")
    }
}

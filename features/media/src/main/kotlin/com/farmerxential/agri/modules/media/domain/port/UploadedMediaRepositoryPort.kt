package com.farmerxential.agri.modules.media.domain.port

import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticity
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticityReason
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime
import java.util.UUID

/** Ingest records for uploaded files. */
interface UploadedMediaRepositoryPort {
    suspend fun save(media: UploadedMedia)
    suspend fun findById(storageKey: String): UploadedMedia?
    suspend fun deleteById(storageKey: String)
    suspend fun markPromoted(storageKey: String)
    /** Staged uploads past their TTL that no entity ever adopted. */
    fun findStagingOlderThan(cutoff: LocalDateTime): Flow<UploadedMedia>
    /** Hold [storageKeys] back from the staging sweep until [until]. */
    suspend fun retainUntil(storageKeys: Collection<String>, until: LocalDateTime)

    /** Records what adopted a file, at promote. */
    suspend fun attachToEntity(storageKey: String, entityType: String, entityId: UUID)

    suspend fun recordAuthenticity(
        storageKey: String,
        verdict: PhotoAuthenticity,
        reasons: List<PhotoAuthenticityReason>
    )

    /** Promoted rows in this tenant carrying [sha256], excluding anything already on [excludeEntityId]. */
    suspend fun findExactMatches(tenantId: UUID, sha256: ByteArray, excludeEntityId: UUID?): List<UploadedMedia>

    /**
     * Every promoted row in this tenant that carries a perceptual hash, excluding [excludeEntityId].
     *
     * Returns the candidates rather than the matches: Hamming distance is not expressible as a
     * predicate an index can serve, so the comparison happens in Kotlin over whatever this returns.
     * The caller is doing a linear scan and knows it.
     */
    suspend fun findPerceptualCandidates(tenantId: UUID, excludeEntityId: UUID?): List<UploadedMedia>

    /** Every verification document adopted onto one person, newest first (V54). */
    suspend fun findDocumentsFor(entityType: String, entityId: UUID): List<UploadedMedia>

    /** Promoted rows the fingerprint backfill has not reached yet, oldest first. */
    fun findWithoutFingerprint(limit: Int): Flow<UploadedMedia>

    suspend fun recordFingerprint(storageKey: String, sha256: ByteArray, phash: Long?, exif: String?)

    /**
     * The worst verdict recorded against any photo of [entityIds], keyed by entity — for showing a
     * reviewer what they are about to approve. Absent means no photo, or none checked.
     */
    suspend fun worstAuthenticityByEntity(
        entityType: String,
        entityIds: Collection<UUID>
    ): Map<UUID, Pair<PhotoAuthenticity, List<PhotoAuthenticityReason>>>
}

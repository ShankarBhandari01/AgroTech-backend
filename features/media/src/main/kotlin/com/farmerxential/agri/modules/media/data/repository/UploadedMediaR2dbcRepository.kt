package com.farmerxential.agri.modules.media.data.repository

import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import java.util.UUID
import com.farmerxential.agri.modules.media.data.entity.UploadedMediaEntity
import com.farmerxential.agri.modules.media.dto.response.EntityAuthenticityRow

@Repository
interface UploadedMediaR2dbcRepository : CoroutineCrudRepository<UploadedMediaEntity, String> {

    /**
     * Un-promoted staging rows older than the cutoff — the GC sweep's work list.
     *
     * A row a live registration draft still points at is NOT abandoned: its retain_until is pushed
     * forward on every save of that draft, and lapses by itself once the draft is submitted, deleted
     * or expires. Without that clause the sweep deletes the photos of a saved registration 24h in,
     * and the person who comes back to finish it finds broken images.
     */
    @Query(
        """
        SELECT * FROM uploaded_media
         WHERE promoted = false
           AND created_at < :cutoff
           AND (retain_until IS NULL OR retain_until < now())
        """
    )
    fun findStagingOlderThan(cutoff: LocalDateTime): Flow<UploadedMediaEntity>

    @Modifying
    @Query("UPDATE uploaded_media SET promoted = true WHERE storage_key = :key")
    suspend fun markPromoted(key: String)

    @Modifying
    @Query("UPDATE uploaded_media SET retain_until = :until WHERE storage_key IN (:keys)")
    suspend fun retainUntil(keys: Collection<String>, until: LocalDateTime): Long

    @Modifying
    @Query(
        """
        UPDATE uploaded_media
           SET entity_type = :entityType, entity_id = :entityId
         WHERE storage_key = :key
        """
    )
    suspend fun attachToEntity(key: String, entityType: String, entityId: UUID): Long

    @Modifying
    @Query(
        """
        UPDATE uploaded_media
           SET authenticity = :verdict,
               authenticity_reasons = :reasons,
               authenticity_checked_at = now()
         WHERE storage_key = :key
        """
    )
    suspend fun recordAuthenticity(key: String, verdict: String, reasons: Json?): Long

    @Modifying
    @Query(
        """
        UPDATE uploaded_media
           SET sha256 = :sha256, phash = :phash, exif = :exif
         WHERE storage_key = :key
        """
    )
    suspend fun recordFingerprint(key: String, sha256: ByteArray, phash: Long?, exif: Json?): Long

    /**
     * Exact duplicates already attached to somebody else.
     *
     * `promoted` matters: a staged row is nobody's yet, and flagging against one would mean two
     * people filling the same form at once accuse each other. The entity exclusion is what makes
     * re-uploading a farmer's own photo during an edit a non-event.
     */
    @Query(
        """
        SELECT * FROM uploaded_media
         WHERE tenant_id = :tenantId
           AND promoted
           AND sha256 = :sha256
           AND (:excludeEntityId IS NULL OR entity_id IS DISTINCT FROM :excludeEntityId)
        """
    )
    fun findExactMatches(tenantId: UUID, sha256: ByteArray, excludeEntityId: UUID?): Flow<UploadedMediaEntity>

    /**
     * Candidates for the near-duplicate scan — every fingerprinted photo in the tenant that is not
     * already this farmer's.
     *
     * ponytail: O(n) per promote, and O(n^2) across a tenant's lifetime. Fine while a tenant holds
     * thousands of photos; at hundreds of thousands the upgrade path is a BK-tree over the Hamming
     * metric, or splitting each 64-bit hash into four 16-bit prefixes and indexing those — two
     * images within distance 3 must share at least one prefix exactly, so an indexed equality on
     * any of the four narrows the scan to a handful before Kotlin compares anything.
     */
    @Query(
        """
        SELECT * FROM uploaded_media
         WHERE tenant_id = :tenantId
           AND promoted
           AND phash IS NOT NULL
           AND (:excludeEntityId IS NULL OR entity_id IS DISTINCT FROM :excludeEntityId)
        """
    )
    fun findPerceptualCandidates(tenantId: UUID, excludeEntityId: UUID?): Flow<UploadedMediaEntity>

    /**
     * One person's verification documents, newest first.
     *
     * Not filtered on `promoted`: a document staged against a registration that is still being
     * reviewed has not been adopted by anything yet, and that is exactly when a reviewer needs to
     * see it. The tenant scope comes from RLS rather than a predicate here.
     */
    @Query(
        """
        SELECT * FROM uploaded_media
         WHERE kind = 'VERIFICATION_DOCUMENT'
           AND entity_type = :entityType
           AND entity_id = :entityId
         ORDER BY created_at DESC, storage_key
        """
    )
    fun findDocumentsFor(entityType: String, entityId: UUID): Flow<UploadedMediaEntity>

    /** The backfill's work list: adopted photos that predate fingerprinting. */
    @Query(
        """
        SELECT * FROM uploaded_media
         WHERE promoted AND sha256 IS NULL
         ORDER BY created_at
         LIMIT :limit
        """
    )
    fun findWithoutFingerprint(limit: Int): Flow<UploadedMediaEntity>

    /**
     * The worst verdict per entity.
     *
     * DISTINCT ON with a severity ordering rather than an aggregate: a reviewer needs the reasons
     * that go with the verdict, and max() over a text column would hand back a verdict from one row
     * and reasons from another. The CASE spells out the order because alphabetically CLEAN beats
     * SUSPECT, which is exactly backwards.
     */
    @Query(
        """
        SELECT DISTINCT ON (entity_id)
               entity_id,
               authenticity,
               authenticity_reasons::text AS reasons
          FROM uploaded_media
         WHERE entity_type = :entityType
           AND entity_id IN (:entityIds)
           AND authenticity IS NOT NULL
         ORDER BY entity_id,
                  CASE authenticity WHEN 'SUSPECT' THEN 0 WHEN 'UNKNOWN' THEN 1 ELSE 2 END
        """
    )
    fun worstAuthenticityByEntity(entityType: String, entityIds: Collection<UUID>): Flow<EntityAuthenticityRow>
}

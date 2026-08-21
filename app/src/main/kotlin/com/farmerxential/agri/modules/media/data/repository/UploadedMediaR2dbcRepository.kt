package com.farmerxential.agri.modules.media.data.repository

import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.LocalDateTime
import com.farmerxential.agri.modules.media.data.entity.UploadedMediaEntity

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
}

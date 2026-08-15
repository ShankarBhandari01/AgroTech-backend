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

    /** Un-promoted staging rows older than the cutoff — the GC sweep's work list. */
    @Query("SELECT * FROM uploaded_media WHERE promoted = false AND created_at < :cutoff")
    fun findStagingOlderThan(cutoff: LocalDateTime): Flow<UploadedMediaEntity>

    @Modifying
    @Query("UPDATE uploaded_media SET promoted = true WHERE storage_key = :key")
    suspend fun markPromoted(key: String)
}

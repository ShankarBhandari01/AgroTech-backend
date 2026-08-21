package com.farmerxential.agri.modules.media.domain.port

import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime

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
}

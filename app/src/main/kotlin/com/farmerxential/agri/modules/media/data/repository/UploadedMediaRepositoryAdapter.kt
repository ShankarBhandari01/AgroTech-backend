package com.farmerxential.agri.modules.media.data.repository

import com.farmerxential.agri.modules.media.data.entity.UploadedMediaEntity
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class UploadedMediaRepositoryAdapter(
    private val repository: UploadedMediaR2dbcRepository,
) : UploadedMediaRepositoryPort {

    override suspend fun save(media: UploadedMedia) {
        repository.save(
            UploadedMediaEntity(
                storageKey = media.storageKey,
                tenantId = media.tenantId,
                kind = media.kind,
                contentType = media.contentType,
                sizeBytes = media.sizeBytes,
                originalName = media.originalName,
                exifLat = media.exifLat,
                exifLng = media.exifLng,
                takenAt = media.takenAt,
                promoted = media.promoted,
                createdBy = media.createdBy,
                // storage_key is a client-assigned natural key, so Spring Data has to be told this
                // is an INSERT — otherwise the UPDATE it issues matches nothing and the row is lost.
            ).apply { isNewRecord = true }
        )
    }

    override suspend fun findById(storageKey: String): UploadedMedia? =
        repository.findById(storageKey)?.toDomain()

    override suspend fun deleteById(storageKey: String) = repository.deleteById(storageKey)

    override suspend fun markPromoted(storageKey: String) {
        repository.markPromoted(storageKey)
    }

    override fun findStagingOlderThan(cutoff: LocalDateTime): Flow<UploadedMedia> =
        repository.findStagingOlderThan(cutoff).map { it.toDomain() }

    override suspend fun retainUntil(storageKeys: Collection<String>, until: LocalDateTime) {
        // An empty IN (...) list is a syntax error in Postgres, not an empty result.
        if (storageKeys.isEmpty()) return
        repository.retainUntil(storageKeys, until)
    }

    private fun UploadedMediaEntity.toDomain() = UploadedMedia(
        storageKey = storageKey,
        tenantId = tenantId,
        kind = kind,
        contentType = contentType,
        sizeBytes = sizeBytes,
        originalName = originalName,
        exifLat = exifLat,
        exifLng = exifLng,
        takenAt = takenAt,
        promoted = promoted,
        createdBy = createdBy,
        retainUntil = retainUntil,
    )
}

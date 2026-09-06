package com.farmerxential.agri.modules.media.data.repository

import com.farmerxential.agri.modules.media.data.entity.UploadedMediaEntity
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticity
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticityReason
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.UUID

@Component
class UploadedMediaRepositoryAdapter(
    private val repository: UploadedMediaR2dbcRepository,
    private val objectMapper: ObjectMapper,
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
                sha256 = media.sha256,
                phash = media.phash,
                exif = media.exif?.let { Json.of(it) },
                documentType = media.documentType,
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

    override suspend fun attachToEntity(storageKey: String, entityType: String, entityId: UUID) {
        repository.attachToEntity(storageKey, entityType, entityId)
    }

    override suspend fun recordAuthenticity(
        storageKey: String,
        verdict: PhotoAuthenticity,
        reasons: List<PhotoAuthenticityReason>
    ) {
        repository.recordAuthenticity(
            storageKey,
            verdict.name,
            // Names, not ordinals, and not the explanations: a reason code has to survive both a
            // reordering of the enum and a rewording of the sentence shown to a reviewer.
            Json.of(objectMapper.writeValueAsString(reasons.map { it.name }))
        )
    }

    override suspend fun findExactMatches(
        tenantId: UUID,
        sha256: ByteArray,
        excludeEntityId: UUID?
    ): List<UploadedMedia> =
        repository.findExactMatches(tenantId, sha256, excludeEntityId).toList().map { it.toDomain() }

    override suspend fun findPerceptualCandidates(tenantId: UUID, excludeEntityId: UUID?): List<UploadedMedia> =
        repository.findPerceptualCandidates(tenantId, excludeEntityId).toList().map { it.toDomain() }

    override suspend fun findDocumentsFor(entityType: String, entityId: UUID): List<UploadedMedia> =
        repository.findDocumentsFor(entityType, entityId).toList().map { it.toDomain() }

    override fun findWithoutFingerprint(limit: Int): Flow<UploadedMedia> =
        repository.findWithoutFingerprint(limit).map { it.toDomain() }

    override suspend fun recordFingerprint(storageKey: String, sha256: ByteArray, phash: Long?, exif: String?) {
        repository.recordFingerprint(storageKey, sha256, phash, exif?.let { Json.of(it) })
    }

    override suspend fun worstAuthenticityByEntity(
        entityType: String,
        entityIds: Collection<UUID>
    ): Map<UUID, Pair<PhotoAuthenticity, List<PhotoAuthenticityReason>>> {
        if (entityIds.isEmpty()) return emptyMap()
        return repository.worstAuthenticityByEntity(entityType, entityIds).toList().mapNotNull { row ->
            val verdict = runCatching { PhotoAuthenticity.valueOf(row.authenticity) }.getOrNull()
                ?: return@mapNotNull null
            row.entityId to (verdict to parseReasons(row.reasons))
        }.toMap()
    }

    /**
     * A reason code this build does not know is dropped rather than fatal. Rolling back a deploy
     * after a new code has been written must not make every affected row unreadable.
     */
    private fun parseReasons(json: String?): List<PhotoAuthenticityReason> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { objectMapper.readValue<List<String>>(json) }
            .getOrDefault(emptyList())
            .mapNotNull { name -> runCatching { PhotoAuthenticityReason.valueOf(name) }.getOrNull() }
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
        sha256 = sha256,
        phash = phash,
        exif = exif?.asString(),
        entityType = entityType,
        entityId = entityId,
        authenticity = authenticity?.let { runCatching { PhotoAuthenticity.valueOf(it) }.getOrNull() },
        authenticityReasons = parseReasons(authenticityReasons?.asString()),
        documentType = documentType,
        createdAt = createdAt,
    )
}

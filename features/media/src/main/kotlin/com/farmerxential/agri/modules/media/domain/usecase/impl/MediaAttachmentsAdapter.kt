package com.farmerxential.agri.modules.media.domain.usecase.impl

import com.farmerxential.agri.contracts.media.MediaAttachments
import com.farmerxential.agri.contracts.media.PhotoVerdict
import com.farmerxential.agri.contracts.media.PromotedMedia
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

@Component
class MediaAttachmentsAdapter(
    private val mediaService: MediaService,
    private val mediaRepository: UploadedMediaRepositoryPort,
) : MediaAttachments {

    override suspend fun promote(key: String?, ownerType: String?, ownerId: UUID?): PromotedMedia? =
        mediaService.promote(key, ownerType, ownerId)?.let { PromotedMedia(it.exifLat, it.exifLng) }

    override suspend fun retain(keys: Collection<String>, until: OffsetDateTime) = mediaService.retain(keys, until)

    override suspend fun gpsFor(keys: Collection<String>): Map<String, Pair<Double, Double>> =
        mediaService.gpsFor(keys)

    override suspend fun worstAuthenticityByEntity(
        entityType: String,
        entityIds: Collection<UUID>,
    ): Map<UUID, PhotoVerdict> =
        mediaRepository.worstAuthenticityByEntity(entityType, entityIds)
            .mapValues { (_, v) -> PhotoVerdict(v.first.name, v.second.map { it.name }) }
}

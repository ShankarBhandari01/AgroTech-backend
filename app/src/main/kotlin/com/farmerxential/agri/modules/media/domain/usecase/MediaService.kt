package com.farmerxential.agri.modules.media.domain.usecase

import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifSubIFDDirectory
import com.drew.metadata.exif.GpsDirectory
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.media.dto.response.UploadedMediaResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.awaitSingleOrNull
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.http.HttpStatus
import org.springframework.http.codec.multipart.FilePart
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.io.ByteArrayInputStream
import java.time.ZoneId
import java.util.UUID
import javax.imageio.ImageIO
import com.farmerxential.agri.infra.storage.FileStoragePort
import com.farmerxential.agri.core.config.FileStorageProperties
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.modules.media.domain.model.MediaKind

/**
 * The upload/serve pipeline: validate → extract EXIF GPS (server-side, authoritative) → stage → record.
 * All image inspection (ImageIO, metadata-extractor) is blocking, so it runs on [Dispatchers.IO], never
 * the WebFlux event loop. Files stay in staging until an entity save calls [promote]; the GC sweep
 * (see MediaCleanupJob) removes any that are never adopted.
 */
@Service
class MediaService(
    private val storage: FileStoragePort,
    private val mediaRepo: UploadedMediaRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val props: FileStorageProperties
) {
    private val logger = LoggerFactory.getLogger(MediaService::class.java)

    data class Gps(val lat: Double, val lng: Double, val takenAt: java.time.LocalDateTime?)

    suspend fun upload(tenantIdStr: String, createdBy: UUID?, kind: MediaKind, filePart: FilePart): UploadedMediaResponse {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown tenant")

        val contentType = filePart.headers().contentType?.let { "${it.type}/${it.subtype}".lowercase() }
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing content type")
        if (contentType !in props.allowedContentTypes) {
            throw ResponseStatusException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported type $contentType (allowed: ${props.allowedContentTypes.joinToString()})"
            )
        }

        val bytes = readAllBytes(filePart)
        if (bytes.isEmpty()) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty file")
        if (bytes.size > props.maxFileSizeBytes) {
            throw ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "File exceeds ${props.maxFileSizeBytes} bytes")
        }

        // Blocking image work off the event loop. Header-only dimension read validates it's a real
        // image of the declared type AND caps size (decompression-bomb guard) without decoding pixels.
        val gps = withContext(Dispatchers.IO) {
            val dims = readImageDimensions(bytes)
                ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "File is not a readable $contentType image")
            if (dims.first > props.maxImageDimension || dims.second > props.maxImageDimension) {
                throw ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Image ${dims.first}x${dims.second} exceeds ${props.maxImageDimension}px per side"
                )
            }
            // GPS only matters for farm photos (feeds location verification); skip for profile pics.
            if (kind == MediaKind.FARM_PHOTO) extractGps(bytes) else null
        }

        val ext = if (contentType.endsWith("png")) "png" else "jpg"
        val key = storage.newKey(ext)
        storage.putStaging(key, bytes)

        mediaRepo.save(
            UploadedMedia(
                storageKey = key,
                tenantId = tenantUuid,
                kind = kind.name,
                contentType = contentType,
                sizeBytes = bytes.size.toLong(),
                originalName = filePart.filename().take(255),
                exifLat = gps?.lat,
                exifLng = gps?.lng,
                takenAt = gps?.takenAt,
                createdBy = createdBy
            )
        )

        return UploadedMediaResponse(
            key = key,
            contentType = contentType,
            sizeBytes = bytes.size.toLong(),
            exifLat = gps?.lat,
            exifLng = gps?.lng,
            hasGps = gps != null,
            url = "/files/$key"
        )
    }

    /** Serve bytes for [key], enforcing tenant ownership. null = missing or belongs to another tenant. */
    suspend fun serve(tenantIdStr: String, key: String): Pair<String, ByteArray>? {
        val tenantUuid = tenantResolver.resolve(tenantIdStr) ?: return null
        val record = mediaRepo.findById(key) ?: return null
        if (record.tenantId != tenantUuid) return null
        val bytes = storage.read(key) ?: return null
        return record.contentType to bytes
    }

    /**
     * Adopt a staged file when an entity save references it: move it to permanent and mark it promoted.
     * Returns the record (carrying the authoritative EXIF GPS) so the caller can verify location.
     * Null/blank key or an unknown key is a no-op returning null.
     */
    suspend fun promote(key: String?): UploadedMedia? {
        if (key.isNullOrBlank()) return null
        val record = mediaRepo.findById(key) ?: return null
        storage.promote(key)
        if (!record.promoted) mediaRepo.markPromoted(key)
        return record
    }

    /**
     * Keep [keys] out of the staging sweep until [until] — the lifetime of the registration draft
     * referencing them. Idempotent and cheap: every autosave calls it, and re-stamping the same
     * instant costs one UPDATE. Unknown keys simply match no rows.
     *
     * Not [promote]: promoting would move the bytes to permanent storage and mark the file adopted,
     * which is a claim that the entity referencing it exists. A draft is precisely the case where it
     * does not yet, and where it may never.
     */
    suspend fun retain(keys: Collection<String>, until: java.time.OffsetDateTime) {
        val clean = keys.filter { it.isNotBlank() }.toSet()
        if (clean.isEmpty()) return
        mediaRepo.retainUntil(clean, until.toLocalDateTime())
    }

    private suspend fun readAllBytes(filePart: FilePart): ByteArray {
        val joined = DataBufferUtils.join(filePart.content()).awaitSingleOrNull() ?: return ByteArray(0)
        return try {
            val arr = ByteArray(joined.readableByteCount())
            joined.read(arr)
            arr
        } finally {
            DataBufferUtils.release(joined)
        }
    }

    /** Header-only width/height (no full pixel decode). Returns null if not a decodable image. */
    private fun readImageDimensions(bytes: ByteArray): Pair<Int, Int>? {
        val iis = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) ?: return null
        iis.use {
            val readers = ImageIO.getImageReaders(it)
            if (!readers.hasNext()) return null
            val reader = readers.next()
            return try {
                reader.input = it
                reader.getWidth(0) to reader.getHeight(0)
            } catch (e: Exception) {
                logger.warn("readImageDimensions: reader threw while reading dimensions: ${e.message}")
                null
            } finally {
                reader.dispose()
            }
        }
    }

    private fun extractGps(bytes: ByteArray): Gps? = try {
        val metadata = ImageMetadataReader.readMetadata(ByteArrayInputStream(bytes))
        val geo = metadata.getFirstDirectoryOfType(GpsDirectory::class.java)?.geoLocation
        if (geo == null || geo.isZero) {
            null
        } else {
            val takenAt = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)
                ?.getDate(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL)
                ?.toInstant()?.atZone(ZoneId.systemDefault())?.toLocalDateTime()
            Gps(geo.latitude, geo.longitude, takenAt)
        }
    } catch (e: Exception) {
        logger.warn("EXIF GPS extraction failed: ${e.message}")
        null
    }
}

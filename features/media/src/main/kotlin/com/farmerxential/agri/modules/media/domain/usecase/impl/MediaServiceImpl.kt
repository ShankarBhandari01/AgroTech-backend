package com.farmerxential.agri.modules.media.domain.usecase.impl

import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifSubIFDDirectory
import com.drew.metadata.exif.GpsDirectory
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.contracts.tenant.PlatformPolicy
import com.farmerxential.agri.modules.media.domain.usecase.PhotoAuthenticityUseCase
import com.farmerxential.agri.modules.media.dto.response.UploadedMediaResponse
import com.farmerxential.agri.modules.media.dto.response.VerificationDocumentResponse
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
import com.farmerxential.agri.modules.media.domain.model.DocumentType
import com.farmerxential.agri.modules.media.domain.model.MediaOwner
import com.farmerxential.agri.modules.media.domain.model.MediaKind
import com.farmerxential.agri.modules.media.domain.model.ImageFingerprint
import com.fasterxml.jackson.databind.ObjectMapper
import java.time.OffsetDateTime

/**
 * Local-disk-backed [MediaService].
 *
 * Nothing here is disk-specific: the bytes go through [FileStoragePort], so the S3 move is a new
 * adapter and a bean swap, not a change to this class. What IS specific to this implementation is
 * the inspection pipeline — ImageIO and metadata-extractor are blocking, so every use of them runs
 * on [Dispatchers.IO] and never the WebFlux event loop.
 */
@Service
class MediaServiceImpl(
    private val storage: FileStoragePort,
    private val mediaRepo: UploadedMediaRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val props: FileStorageProperties,
    private val photoAuthenticity: PhotoAuthenticityUseCase,
    private val objectMapper: ObjectMapper,
    private val platformPolicy: PlatformPolicy
) : MediaService {
    private val logger = LoggerFactory.getLogger(MediaServiceImpl::class.java)

    data class Gps(val lat: Double, val lng: Double, val takenAt: java.time.LocalDateTime?)

    /** Everything read out of the bytes in one pass, so the file is decoded once rather than thrice. */
    private data class Inspection(
        val gps: Gps?,
        val exif: Map<String, String>?,
        val sha256: ByteArray,
        val phash: Long?
    )

    override suspend fun upload(
        tenantIdStr: String,
        createdBy: UUID?,
        kind: MediaKind,
        filePart: FilePart,
        documentType: DocumentType?
    ): UploadedMediaResponse {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown tenant")

        // Refused here rather than silently ignored. A client that sends a document type with a
        // profile picture has misunderstood something, and storing the field on a row nothing reads
        // it from would hide the misunderstanding until a reviewer wondered where the NIN slip went.
        if (documentType != null && kind != MediaKind.VERIFICATION_DOCUMENT) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "documentType only applies to a ${MediaKind.VERIFICATION_DOCUMENT} upload"
            )
        }
        if (kind == MediaKind.VERIFICATION_DOCUMENT && documentType == null) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "documentType is required for a ${MediaKind.VERIFICATION_DOCUMENT} upload " +
                    "(one of ${DocumentType.entries.joinToString()})"
            )
        }
        val contentType = filePart.normalisedContentType()

        val allowed = if (kind == MediaKind.VERIFICATION_DOCUMENT) {
            props.allowedDocumentContentTypes
        } else {
            props.allowedContentTypes
        }

        if (contentType !in allowed) {
            throw ResponseStatusException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported type $contentType for $kind (allowed: ${allowed.joinToString()})"
            )
        }
        // Reading the part is non-blocking: readAllBytes joins the DataBuffer flux reactively
        // (awaitSingleOrNull), so nothing here parks a Netty thread — the copy into a ByteArray is
        // a memcpy. The genuinely expensive work is decode/hash/EXIF below, and that is already
        // fenced inside withContext(Dispatchers.IO). Size is bounded by spring.codec.max-in-memory-size
        // and the maxFileSizeBytes check immediately below, so the array cannot grow unbounded.
        val bytes = readAllBytes(filePart)
        if (bytes.isEmpty()) throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty file")
        if (bytes.size > props.maxFileSizeBytes) {
            throw ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "File exceeds ${props.maxFileSizeBytes} bytes")
        }

        // Blocking image work off the event loop. Header-only dimension read validates it's a real
        // image of the declared type AND caps size (decompression-bomb guard) without decoding pixels.
        val inspection = withContext(Dispatchers.IO) {
            // A PDF has no dimensions to read and no pixels to hash, so the image path is skipped
            // for it entirely. sha256 is not skipped: it works on any bytes, and the exact-duplicate
            // check matters MORE for documents than for photographs — two farmers whose fields look
            // alike is a coincidence, two farmers sharing a NIN slip is not.
            if (contentType == PDF_CONTENT_TYPE) {
                return@withContext Inspection(
                    gps = null,
                    exif = null,
                    sha256 = ImageFingerprint.sha256(bytes),
                    // Every NIN slip has the same layout. A perceptual hash over documents would
                    // report near-duplicates for every pair of them and drown the real signal.
                    phash = null,
                )
            }

            val dims = readImageDimensions(bytes)
                ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "File is not a readable $contentType image")
            if (dims.first > props.maxImageDimension || dims.second > props.maxImageDimension) {
                throw ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Image ${dims.first}x${dims.second} exceeds ${props.maxImageDimension}px per side"
                )
            }
            // Metadata is now read for EVERY kind, not just farm photos. It used to be skipped for
            // profile pictures because only farm photos needed GPS — but a recycled farmer PORTRAIT
            // is the likeliest reuse of all, and skipping the read left the one path that most
            // needed a fingerprint with no metadata at all.
            //
            // The fingerprints are computed here, from the same bytes, in the same block, for the
            // same reason V19 gives for the GPS: this is the last point at which the file is known
            // to be the one the client actually sent.
            Inspection(
                gps = extractGps(bytes),
                exif = extractExifTags(bytes),
                sha256 = ImageFingerprint.sha256(bytes),
                // Null when the bytes will not decode — recorded as null rather than as a zero,
                // which is a legitimate hash value. Also null for a scanned DOCUMENT, even though
                // it decoded: every NIN slip has the same layout, so near-duplicate would fire on
                // every pair of them and bury the exact match that actually means something.
                phash = if (kind.isPhoto) ImageFingerprint.perceptual(bytes) else null,
            )
        }
        val gps = inspection.gps

        val ext = when {
            contentType == PDF_CONTENT_TYPE -> "pdf"
            contentType.endsWith("png") -> "png"
            else -> "jpg"
        }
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
                createdBy = createdBy,
                sha256 = inspection.sha256,
                phash = inspection.phash,
                exif = inspection.exif?.let { objectMapper.writeValueAsString(it) },
                documentType = documentType?.name,
            )
        )
        // Verified: files land under app.storage.local.base-path (default ./data/uploads), in
        // `staging/` until an entity save promotes them to `permanent/`. Spring spools the multipart
        // part itself to a temp file first (spring.webflux.multipart.max-in-memory-size), which is a
        // different location and not the one that persists.
        //
        // The default is RELATIVE, so it resolves against the process working directory: started
        // from the repo root you get <repo>/data/uploads, started from app/ you get a second, empty
        // store and every previously uploaded file 404s. Set STORAGE_BASE_PATH to an absolute path
        // anywhere the working directory is not guaranteed.
        return UploadedMediaResponse(
            key = key,
            contentType = contentType,
            sizeBytes = bytes.size.toLong(),
            documentType = documentType?.name,
            exifLat = gps?.lat,
            exifLng = gps?.lng,
            hasGps = gps != null,
            url = "/files/$key"
        )
    }

    /**
     * The verification documents held for one person, for the reviewer deciding on their
     * registration.
     *
     * Tenant-scoped by RLS on the query, not by a check here — the same protection `serve` gets by
     * comparing the row's tenant, arrived at through the policy rather than by hand.
     */
    override suspend fun listDocuments(ownerId: UUID): List<VerificationDocumentResponse> =
        mediaRepo.findDocumentsFor(MediaOwner.USER, ownerId).map { doc ->
            VerificationDocumentResponse(
                key = doc.storageKey,
                documentType = doc.documentType,
                contentType = doc.contentType,
                sizeBytes = doc.sizeBytes,
                originalName = doc.originalName,
                uploadedAt = doc.createdAt,
                authenticity = doc.authenticity?.name,
                authenticityReasons = doc.authenticityReasons.map { it.name },
                url = "/files/${doc.storageKey}"
            )
        }

    /** Serve bytes for [key], enforcing tenant ownership. null = missing or belongs to another tenant. */
    override suspend fun serve(tenantIdStr: String, key: String): Pair<String, ByteArray>? {
        val tenantUuid = tenantResolver.resolve(tenantIdStr) ?: return null
        val record = mediaRepo.findById(key) ?: return null
        if (record.tenantId != tenantUuid) return null
        val bytes = storage.read(key) ?: return null
        return record.contentType to bytes
    }

    /**
     * Adopt a staged file when an entity save references it: move it to permanent, mark it promoted,
     * record WHO it was attached to, and check it for reuse.
     * Returns the record (carrying the authoritative EXIF GPS) so the caller can verify location.
     * Null/blank key or an unknown key is a no-op returning null.
     *
     * [ownerId] is the FARMER for both kinds of photo, not the farm and not the uploader. A farm
     * photo shared between two of one farmer's own plots is untidy; the same photo across two
     * farmers is the fraud, so the farmer is the unit the duplicate check is scoped by. Passing null
     * still promotes — a caller with no owner to name simply gets no authenticity check.
     */
    override suspend fun promote(key: String?, ownerType: String?, ownerId: UUID?): UploadedMedia? {
        if (key.isNullOrBlank()) return null
        val record = mediaRepo.findById(key) ?: return null
        storage.promote(key)
        if (!record.promoted) mediaRepo.markPromoted(key)

        if (ownerType != null && ownerId != null) {
            mediaRepo.attachToEntity(key, ownerType, ownerId)
            // Ordered: attach first, so the duplicate scan's "anything not already this farmer's"
            // exclusion sees this row as belonging to them and cannot match the photo against
            // itself. check() is best-effort by contract and never throws.
            //
            // Platform-wide, not per-tenant: this is a fraud control, and a per-tenant switch would
            // hand the organisation whose staff were reusing photographs the ability to disable the
            // detection. Reading it fails safe — an unreadable settings row yields the default,
            // which is enabled.
            if (platformPolicy.photoAuthenticityEnabled()) {
                photoAuthenticity.check(record, ownerId)
            }
        }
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
    override suspend fun gpsFor(keys: Collection<String>): Map<String, Pair<Double, Double>> {
        val clean = keys.filter { it.isNotBlank() }.toSet()
        if (clean.isEmpty()) return emptyMap()
        // ponytail: one findById per key. Callers ask about a single farmer's plots, so this is a
        // handful of lookups; add a findAllByIds to the port if a list screen ever needs it.
        return clean.mapNotNull { key ->
            val media = mediaRepo.findById(key) ?: return@mapNotNull null
            val lat = media.exifLat ?: return@mapNotNull null
            val lng = media.exifLng ?: return@mapNotNull null
            key to (lat to lng)
        }.toMap()
    }

    override suspend fun retain(keys: Collection<String>, until: OffsetDateTime) {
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

    /**
     * Every EXIF tag in the file, flattened to `name -> description`.
     *
     * The whole set rather than the three tags today's rules read, because the expensive part is
     * opening the file and the cheap part is keeping what was already parsed — and a rule added
     * next month can then be run against photos uploaded this month instead of only future ones.
     *
     * Descriptions, not raw values: metadata-extractor's description is the human-readable rendering
     * ("Adobe Photoshop 24.0" rather than a byte array), which is what both the rules and a reviewer
     * looking at the JSON actually want.
     *
     * Null rather than an empty map when the file carries nothing, so "no metadata at all" and "read
     * failed" are not stored as the same thing as "metadata present but empty".
     */
    private fun extractExifTags(bytes: ByteArray): Map<String, String>? = try {
        val metadata = ImageMetadataReader.readMetadata(ByteArrayInputStream(bytes))
        val tags = buildMap {
            for (directory in metadata.directories) {
                for (tag in directory.tags) {
                    val value = tag.description?.takeIf { it.isNotBlank() } ?: continue
                    // First writer wins: the same tag name appears in several directories (IFD0 and
                    // the thumbnail IFD both carry Make), and the first is the image's own.
                    putIfAbsent(tag.tagName, value.take(MAX_EXIF_VALUE_LENGTH))
                }
            }
        }
        tags.ifEmpty { null }
    } catch (e: Exception) {
        logger.warn("EXIF tag extraction failed: ${e.message}")
        null
    }

    private companion object {
        /** A UserComment can hold a novel. Nothing here reads more than a phrase. */
        const val MAX_EXIF_VALUE_LENGTH = 512

        const val PDF_CONTENT_TYPE = "application/pdf"
    }
}

/**
 * The part's content type as a bare lowercase `type/subtype`, or a 400 when the client sent none.
 *
 * Parameters are dropped deliberately: a browser may send `image/jpeg; charset=binary`, and the
 * allow-lists are exact strings, so comparing the raw header would reject a legitimate upload.
 * Lowercased for the same reason — `IMAGE/JPEG` is a valid header and not a member of any list.
 */
internal fun FilePart.normalisedContentType(): String =
    headers().contentType?.let { "${it.type}/${it.subtype}".lowercase() }
        ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing content type")

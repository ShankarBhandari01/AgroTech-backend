package com.farmerxential.agri.modules.media.domain.usecase

import com.farmerxential.agri.modules.media.domain.model.DocumentType
import com.farmerxential.agri.modules.media.domain.model.MediaKind
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import com.farmerxential.agri.modules.media.dto.response.UploadedMediaResponse
import com.farmerxential.agri.modules.media.dto.response.VerificationDocumentResponse
import org.springframework.http.codec.multipart.FilePart
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The upload/serve pipeline: validate → extract EXIF GPS (server-side, authoritative) → stage →
 * record.
 *
 * A file is staged on [upload] and stays there until an entity save [promote]s it; the GC sweep (see
 * MediaCleanupJob) removes anything never adopted. That two-step is the whole reason this is a
 * contract rather than a wrapper over the storage port — the lifecycle, the tenant check in [serve],
 * and the reuse detection on [promote] are policy, and policy is what callers depend on.
 *
 * Where the bytes physically live is NOT this interface's concern and never was: that seam is
 * [com.farmerxential.agri.infra.storage.FileStoragePort], and moving from local disk to S3 means
 * writing an adapter for it, with nothing here or in any caller changing.
 */
interface MediaService {

    /**
     * Validate, inspect and stage an uploaded part.
     *
     * [documentType] is required for [MediaKind.VERIFICATION_DOCUMENT] and rejected for the photo
     * kinds — both are 400s rather than a silently ignored field, because a document stored with no
     * type is one a reviewer cannot identify later.
     */
    suspend fun upload(
        tenantIdStr: String,
        createdBy: UUID?,
        kind: MediaKind,
        filePart: FilePart,
        documentType: DocumentType? = null
    ): UploadedMediaResponse

    /**
     * The verification documents held for one person, for the reviewer deciding on their
     * registration. Tenant-scoped by RLS on the query rather than by a check in code.
     */
    suspend fun listDocuments(ownerId: UUID): List<VerificationDocumentResponse>

    /**
     * Bytes for [key] as `contentType to bytes`, enforcing tenant ownership.
     *
     * Null means missing OR belonging to another tenant, deliberately conflated: distinguishing them
     * would tell a caller that a key they cannot read nonetheless exists.
     */
    suspend fun serve(tenantIdStr: String, key: String): Pair<String, ByteArray>?

    /**
     * Adopt a staged file when an entity save references it: move it to permanent, mark it promoted,
     * record who it was attached to, and check it for reuse. Returns the record — carrying the
     * authoritative EXIF GPS — so the caller can verify location.
     *
     * A null, blank, or unknown key is a no-op returning null rather than an error, which is what
     * makes a resubmitted form idempotent.
     *
     * [ownerId] is the FARMER for both kinds of photo — not the farm, not the uploader. A photo
     * shared between two of one farmer's own plots is untidy; the same photo across two farmers is
     * the fraud this detects, so the farmer is the unit the duplicate check is scoped by.
     */
    suspend fun promote(key: String?, ownerType: String? = null, ownerId: UUID? = null): UploadedMedia?

    /**
     * Hold staged files past the sweep, without adopting them.
     *
     * For drafts specifically. [promote] would move bytes to permanent storage and mark the file
     * adopted — a claim that the referencing entity exists, which for a draft is exactly what is not
     * yet true and may never be.
     */
    suspend fun retain(keys: Collection<String>, until: OffsetDateTime)

    /**
     * Server-extracted EXIF GPS for the given storage keys, as `key -> (lat, lng)`.
     *
     * For callers that REFERENCE a file rather than copying its metadata onto their own row. A farm
     * stores farm_photo and nothing else about the photo; where it was taken is a property of the
     * file and is read from here, so the two can never disagree.
     *
     * Keys with no GPS, or that do not exist, are simply absent from the map.
     */
    suspend fun gpsFor(keys: Collection<String>): Map<String, Pair<Double, Double>>
}

package com.farmerxential.agri.modules.media.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.media.domain.model.DocumentType
import com.farmerxential.agri.modules.media.domain.model.MediaKind
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.media.controller.FilesApi
import com.farmerxential.agri.modules.media.dto.response.UploadedMediaResponse
import com.farmerxential.agri.modules.media.dto.response.VerificationDocumentResponse
import java.util.UUID
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.codec.multipart.FilePart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@RestController
class FilesController(
    private val mediaService: MediaService
) : FilesApi {

    override suspend fun upload(
        kind: String,
        documentType: String?,
        file: FilePart,
        user: CurrentUser
    ): ApiResponse<UploadedMediaResponse> {
        val mediaKind = MediaKind.fromOrNull(kind)
            ?: throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown kind '$kind' (expected one of ${MediaKind.entries.joinToString()})"
            )
        // Parsed here so an unknown value is a 400 naming the accepted list, rather than a null that
        // MediaService would then reject as "documentType is required" — technically true and
        // useless to whoever just sent NIN_CARD instead of NIN_SLIP.
        val docType = documentType?.takeIf { it.isNotBlank() }?.let {
            DocumentType.fromOrNull(it) ?: throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown documentType '$it' (expected one of ${DocumentType.entries.joinToString()})"
            )
        }
        val result = mediaService.upload(user.tenantId, user.userId, mediaKind, file, docType)
        return ApiResponse(success = true, message = "File uploaded.", data = result)
    }

    override suspend fun listDocuments(
        userId: UUID,
        user: CurrentUser
    ): ApiResponse<List<VerificationDocumentResponse>> {
        val documents = mediaService.listDocuments(userId)
        return ApiResponse(success = true, message = "Verification documents retrieved", data = documents)
    }

    override suspend fun serve(key: String, user: CurrentUser): ResponseEntity<ByteArray> {
        val (contentType, bytes) = mediaService.serve(user.tenantId, key)
            ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_TYPE, contentType)
            // Private (per-tenant) and immutable — the key is content-unique, so cache hard on the client.
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=86400, immutable")
            .body(bytes)
    }
}

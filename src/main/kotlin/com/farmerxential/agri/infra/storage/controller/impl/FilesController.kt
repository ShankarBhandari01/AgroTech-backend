package com.farmerxential.agri.infra.storage.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.infra.storage.MediaKind
import com.farmerxential.agri.infra.storage.MediaService
import com.farmerxential.agri.infra.storage.controller.FilesApi
import com.farmerxential.agri.infra.storage.dto.UploadedMediaResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.codec.multipart.FilePart
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@RestController
class FilesController(
    private val mediaService: MediaService
) : FilesApi {

    override suspend fun upload(
        tenantId: String,
        kind: String,
        file: FilePart,
        authentication: Authentication
    ): ApiResponse<UploadedMediaResponse> {
        val mediaKind = MediaKind.fromOrNull(kind)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown kind '$kind' (expected PROFILE_PICTURE or FARM_PHOTO)")
        // The JWT subject is the user id — best-effort, only used for auditing who uploaded.
        val createdBy = runCatching { UUID.fromString(authentication.name) }.getOrNull()
        val result = mediaService.upload(tenantId, createdBy, mediaKind, file)
        return ApiResponse(success = true, message = "File uploaded.", data = result)
    }

    override suspend fun serve(key: String, authentication: Authentication): ResponseEntity<ByteArray> {
        val tenantId = (authentication as? JwtAuthenticationToken)?.token?.getClaimAsString("tenantId")
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        val (contentType, bytes) = mediaService.serve(tenantId, key)
            ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_TYPE, contentType)
            // Private (per-tenant) and immutable — the key is content-unique, so cache hard on the client.
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=86400, immutable")
            .body(bytes)
    }
}

package com.farmerxential.agri.modules.media.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.media.dto.response.UploadedMediaResponse
import com.farmerxential.agri.modules.media.dto.response.VerificationDocumentResponse
import java.util.UUID
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.codec.multipart.FilePart
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart

@Tag(name = "Files")
@RequestMapping("/files")
interface FilesApi {

    @Operation(
        summary = "Upload a photo or a verification document (multipart/form-data)",
        description = "kind is PROFILE_PICTURE, FARM_PHOTO or VERIFICATION_DOCUMENT. " +
            "documentType is REQUIRED for VERIFICATION_DOCUMENT (NIN_SLIP, VOTERS_CARD, " +
            "DRIVERS_LICENSE, INTERNATIONAL_PASSPORT, BVN_SLIP, LAND_TITLE, PROOF_OF_ADDRESS, " +
            "OTHER) and rejected for the two photo kinds. Documents additionally accept " +
            "application/pdf; photos do not."
    )
    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @PreAuthorize(Authz.FILE_UPLOAD)
    suspend fun upload(
        @RequestParam kind: String,
        @RequestParam(required = false) documentType: String? = null,
        @RequestPart("file") file: FilePart,
        user: CurrentUser
    ): ApiResponse<UploadedMediaResponse>

    @Operation(
        summary = "List the verification documents held for one person",
        description = "For the reviewer deciding on a registration. Returns the documents adopted " +
            "onto this user, each with its type and its authenticity verdict."
    )
    @GetMapping("/documents/{userId}")
    // FARMERS_REVIEW, not FILE_UPLOAD: uploading your own farmer's documents and reading somebody's
    // identity papers are different privileges, and this one is the reviewer's.
    @PreAuthorize(Authz.FARMERS_REVIEW)
    suspend fun listDocuments(
        @PathVariable userId: UUID,
        user: CurrentUser
    ): ApiResponse<List<VerificationDocumentResponse>>

    // Tenant comes from the JWT (via CurrentUser), NOT the X-Tenant header: images load via <img src>,
    // which can't send that header (only the accessToken cookie), so header-based scoping would fall
    // back to the default tenant and break serving for every other tenant.
    @Operation(summary = "Serve an uploaded file by key (tenant-scoped via the JWT)")
    @GetMapping("/{key}")
    suspend fun serve(
        @PathVariable key: String,
        user: CurrentUser
    ): ResponseEntity<ByteArray>
}

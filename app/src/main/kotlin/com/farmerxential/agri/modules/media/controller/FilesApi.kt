package com.farmerxential.agri.modules.media.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.media.dto.response.UploadedMediaResponse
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

    @Operation(summary = "Upload a profile or farm photo (multipart/form-data)")
    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @PreAuthorize(Authz.FILE_UPLOAD)
    suspend fun upload(
        @RequestParam kind: String,
        @RequestPart("file") file: FilePart,
        user: CurrentUser
    ): ApiResponse<UploadedMediaResponse>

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

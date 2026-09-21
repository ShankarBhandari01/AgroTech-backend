package com.farmerxential.agri.modules.users.drafts.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.drafts.dto.request.SaveRegistrationDraftRequest
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftResponse
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftSummaryResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import java.util.UUID

/**
 * Unfinished farmer registrations, private to whoever started them.
 *
 * Gated on FARMERS_CREATE rather than a new permission: if you may create a farmer you may draft
 * one, and a fresh permission nobody's role grants yet would 403 everybody on day one — the trap
 * Authz documents for the session endpoints.
 */
@Tag(name = "Registration drafts", description = "Save and resume an in-progress farmer registration")
@RequestMapping("/admin-dashboard/registration-drafts")
interface RegistrationDraftApi {

    @Operation(summary = "Start a draft")
    @PostMapping
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun create(
        user: CurrentUser,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse>

    @Operation(summary = "Autosave a draft; 409 if it was changed elsewhere")
    @PutMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun save(
        user: CurrentUser,
        @PathVariable id: UUID,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse>

    @Operation(summary = "List the caller's own drafts, most recently edited first")
    @GetMapping
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun list(user: CurrentUser): ApiResponse<List<RegistrationDraftSummaryResponse>>

    @Operation(summary = "Load a draft back into the form")
    @GetMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun get(user: CurrentUser, @PathVariable id: UUID): ApiResponse<RegistrationDraftResponse>

    @Operation(summary = "Discard a draft")
    @DeleteMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun delete(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing>
}

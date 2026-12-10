package com.farmerxential.agri.modules.crops.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.dto.request.CreateCropRequest
import com.farmerxential.agri.modules.crops.dto.request.UpdateCropRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.util.UUID

/**
 * The crops reference list, and the admin surface for managing it.
 *
 * **This list is global** — `crops` has no `tenant_id`, so a crop added here appears in every
 * tenant's registration picker and one removed disappears from all of them. Same as `specialties`
 * and `regions`. The mutations are gated to managers for that reason.
 */
@Tag(name = "Crops", description = "Crop directory and reference data operations")
@RequestMapping("/admin-dashboard/crops")
interface CropsApi {

    @Operation(summary = "Get list of all supported crop types")
    @GetMapping
    @PreAuthorize(Authz.CROPS_READ)
    suspend fun getCrops(): ApiResponse<List<Crop>>

    @Operation(summary = "One page of the crop catalogue, for administration")
    @GetMapping("/paged")
    @PreAuthorize(Authz.CROPS_READ)
    suspend fun getCropsPaged(
        @RequestParam(required = false) search: String? = null,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): ApiResponse<PagedResponse<Crop>>

    @Operation(summary = "Add a crop to the reference list (idempotent by name)")
    @PostMapping
    @PreAuthorize(Authz.CROPS_MANAGE)
    suspend fun createCrop(@Valid @RequestBody request: CreateCropRequest): ApiResponse<Crop>

    @Operation(summary = "Rename a crop")
    @PatchMapping("/{id}")
    @PreAuthorize(Authz.CROPS_MANAGE)
    suspend fun updateCrop(@PathVariable id: UUID, @Valid @RequestBody request: UpdateCropRequest): ApiResponse<Crop>

    @Operation(summary = "Delete a crop; refused with a 409 if any farm or crop-health row uses it")
    @DeleteMapping("/{id}")
    @PreAuthorize(Authz.CROPS_MANAGE)
    suspend fun deleteCrop(@PathVariable id: UUID): ApiResponse<Nothing>
}

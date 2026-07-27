package com.farmerxential.agri.modules.regions.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import com.farmerxential.agri.modules.regions.domain.usecase.RegionService
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/** Mounted at /admin-dashboard/regions — same URL surface as before the god-controller split, just owned by the regions module now. */
@RestController
@RequestMapping("/admin-dashboard/regions")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class RegionsController(
    private val regionService: RegionService
) {

    @GetMapping
    suspend fun getRegions(): ApiResponse<List<Region>> {
        val list = regionService.getAllRegions().toList()
        return ApiResponse(success = true, message = "Regions fetched successfully.", data = list)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createRegion(@Valid @RequestBody request: CreateRegionRequest): ApiResponse<Region> {
        val data = regionService.createRegion(request)
        return ApiResponse(success = true, message = "Region created successfully.", data = data)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PatchMapping("/{id}")
    suspend fun updateRegion(@PathVariable id: UUID, @Valid @RequestBody request: UpdateRegionRequest): ApiResponse<Region> {
        val data = regionService.updateRegion(id, request)
        return ApiResponse(success = true, message = "Region updated successfully.", data = data)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @DeleteMapping("/{id}")
    suspend fun deleteRegion(@PathVariable id: UUID): ApiResponse<Nothing> {
        regionService.deleteRegion(id)
        return ApiResponse(success = true, message = "Region deleted successfully.")
    }
}

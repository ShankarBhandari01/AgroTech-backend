package com.farmerxential.agri.modules.regions.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Regions", description = "Geographic region directory and boundary management operations")
@RequestMapping("/admin-dashboard/regions")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
interface RegionsApi {

    @Operation(summary = "Get list of all registered regions")
    @GetMapping
    suspend fun getRegions(): ApiResponse<List<Region>>

    @Operation(summary = "Create a new geographic region")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createRegion(@Valid @RequestBody request: CreateRegionRequest): ApiResponse<Region>

    @Operation(summary = "Update region details")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PatchMapping("/{id}")
    suspend fun updateRegion(@PathVariable id: UUID, @Valid @RequestBody request: UpdateRegionRequest): ApiResponse<Region>

    @Operation(summary = "Delete region")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @DeleteMapping("/{id}")
    suspend fun deleteRegion(@PathVariable id: UUID): ApiResponse<Nothing>
}

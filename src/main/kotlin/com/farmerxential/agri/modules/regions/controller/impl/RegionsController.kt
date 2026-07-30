package com.farmerxential.agri.modules.regions.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.regions.controller.RegionsApi
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.domain.usecase.RegionService
import com.farmerxential.agri.modules.regions.dto.request.CreateRegionRequest
import com.farmerxential.agri.modules.regions.dto.request.UpdateRegionRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class RegionsController(
    private val regionService: RegionService
) : RegionsApi {

    override suspend fun getRegions(): ApiResponse<List<Region>> {
        val list = regionService.getAllRegions().toList()
        return ApiResponse(success = true, message = "Regions fetched successfully.", data = list)
    }

    override suspend fun createRegion(@Valid @RequestBody request: CreateRegionRequest): ApiResponse<Region> {
        val data = regionService.createRegion(request)
        return ApiResponse(success = true, message = "Region created successfully.", data = data)
    }

    override suspend fun updateRegion(@PathVariable id: UUID, @Valid @RequestBody request: UpdateRegionRequest): ApiResponse<Region> {
        val data = regionService.updateRegion(id, request)
        return ApiResponse(success = true, message = "Region updated successfully.", data = data)
    }

    override suspend fun deleteRegion(@PathVariable id: UUID): ApiResponse<Nothing> {
        regionService.deleteRegion(id)
        return ApiResponse(success = true, message = "Region deleted successfully.")
    }
}

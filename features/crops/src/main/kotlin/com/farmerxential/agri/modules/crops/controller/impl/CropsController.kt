package com.farmerxential.agri.modules.crops.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.crops.controller.CropsApi
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.usecase.CropService
import com.farmerxential.agri.modules.crops.dto.request.CreateCropRequest
import com.farmerxential.agri.modules.crops.dto.request.UpdateCropRequest
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class CropsController(
    private val cropService: CropService
) : CropsApi {

    override suspend fun getCrops(): ApiResponse<List<Crop>> {
        val list = cropService.getAllCrops().toList()
        return ApiResponse(success = true, message = "Crops fetched successfully.", data = list)
    }

    override suspend fun getCropsPaged(
        @RequestParam(required = false) search: String?,
        @RequestParam page: Int,
        @RequestParam limit: Int
    ): ApiResponse<PagedResponse<Crop>> {
        val data = cropService.page(search, page, limit)
        return ApiResponse(success = true, message = "Crops fetched successfully.", data = data)
    }

    override suspend fun createCrop(@RequestBody request: CreateCropRequest): ApiResponse<Crop> {
        val data = cropService.create(request.name)
        return ApiResponse(success = true, message = "Crop created successfully.", data = data)
    }

    override suspend fun updateCrop(@PathVariable id: UUID, @RequestBody request: UpdateCropRequest): ApiResponse<Crop> {
        val data = cropService.rename(id, request.name)
        return ApiResponse(success = true, message = "Crop updated successfully.", data = data)
    }

    override suspend fun deleteCrop(@PathVariable id: UUID): ApiResponse<Nothing> {
        cropService.delete(id)
        return ApiResponse(success = true, message = "Crop deleted successfully.")
    }
}

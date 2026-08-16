package com.farmerxential.agri.modules.crops.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.crops.controller.CropsApi
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.usecase.CropService
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.RestController

@RestController
class CropsController(
    private val cropService: CropService
) : CropsApi {

    override suspend fun getCrops(): ApiResponse<List<Crop>> {
        val list = cropService.getAllCrops().toList()
        return ApiResponse(success = true, message = "Crops fetched successfully.", data = list)
    }
}

package com.farmerxential.agri.modules.crops.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.usecase.CropService
import kotlinx.coroutines.flow.toList
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * Read-only, matching Nest's own AdminDashboardRepository (which never exposed crop mutation
 * endpoints either).
 */
@RestController
@RequestMapping("/admin-dashboard/crops")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class CropsController(
    private val cropService: CropService
) {
    @GetMapping
    suspend fun getCrops(): ApiResponse<List<Crop>> {
        val list = cropService.getAllCrops().toList()
        return ApiResponse(success = true, message = "Crops fetched successfully.", data = list)
    }
}

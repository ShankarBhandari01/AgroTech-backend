package com.farmerxential.agri.modules.crops.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.crops.domain.model.Crop
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping

@Tag(name = "Crops", description = "Crop directory and reference data operations")
@RequestMapping("/admin-dashboard/crops")
interface CropsApi {

    @Operation(summary = "Get list of all supported crop types")
    @GetMapping
    @PreAuthorize(Authz.CROPS_READ)
    suspend fun getCrops(): ApiResponse<List<Crop>>
}

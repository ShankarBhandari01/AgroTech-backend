package com.farmerxential.agri.modules.machinelearning.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.machinelearning.controller.PredictionApi
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.RiskBand
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionJobResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class PredictionController(
    private val predictionService: PredictionService
) : PredictionApi {

    override suspend fun mlHealth(): ApiResponse<Map<String, Boolean>> {
        val data = predictionService.checkMlServiceHealth()
        return ApiResponse(
            success = true,
            message = "ML service readiness",
            data = data
        )
    }

    override suspend fun predictColdstart(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: ColdstartPredictRequest
    ): ApiResponse<ColdstartPredictResponse> {
        val result = predictionService.enqueueColdstartPrediction(tenantId, request)
        return ApiResponse(
            success = true,
            message = "Coldstart prediction submitted",
            data = result
        )
    }

    override suspend fun predictFarmer(
        @CurrentTenant tenantId: String,
        @PathVariable farmerId: UUID,
        @RequestBody(required = false) request: FarmerPredictRequest?
    ): ApiResponse<PredictionJobResponse> {
        val result = predictionService.enqueueFarmerRiskPrediction(tenantId, farmerId, request ?: FarmerPredictRequest())
        return ApiResponse(
            success = true,
            message = "AI prediction job queued",
            data = result
        )
    }

    override suspend fun getCropHealth(
        @CurrentTenant tenantId: String,
        @RequestParam latitude: Double,
        @RequestParam longitude: Double
    ): ApiResponse<PredictionJobResponse> {
        val result = predictionService.enqueueCropHealthPrediction(tenantId, latitude, longitude)
        return ApiResponse(success = true, message = "Crop health inference job enqueued", data = result)
    }

    override suspend fun getPredictionStatus(@PathVariable jobId: String): ApiResponse<PredictionStatusResponse> {
        val result = predictionService.getPredictionStatus(jobId)
        return ApiResponse(
            success = true,
            message = "Prediction status retrieved",
            data = result
        )
    }

    override suspend fun getPredictions(
        @CurrentTenant tenantId: String
    ): Flow<FarmerPrediction> {
        return predictionService.getPredictionHistory(tenantId)
    }

    override suspend fun getFarmerPredictions(
        @CurrentTenant tenantId: String,
        @PathVariable farmerId: UUID,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(required = false) riskBand: RiskBand?,
        @RequestParam(required = false) taskType: String?
    ): ApiResponse<PagedResponse<FarmerPrediction>> {
        val result = predictionService.getFarmerPredictionHistory(tenantId, farmerId, page, limit, riskBand, taskType)
        return ApiResponse(
            success = true,
            message = "Farmer prediction history retrieved",
            data = result
        )
    }
}

package com.farmerxential.agri.modules.machinelearning.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionJobResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/ml")
class PredictionController(
    private val predictionService: PredictionService
) {

    @PostMapping("/coldstart/predict")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun predictColdstart(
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

    @PostMapping("/farmers/{farmerId}/predict")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun predictFarmer(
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

    // Mirrors Nest's GET /ml/crop-health exactly, including the unusual GET-returning-201 status
    // code — a system-wide crop-health inference job, not scoped to any real farmer.
    @GetMapping("/crop-health")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun getCropHealth(@CurrentTenant tenantId: String): ApiResponse<PredictionJobResponse> {
        val result = predictionService.enqueueCropHealthPrediction(tenantId)
        return ApiResponse(success = true, message = "Crop health inference job enqueued", data = result)
    }

    @GetMapping("/predict_status/{jobId}")
    suspend fun getPredictionStatus(@PathVariable jobId: String): ApiResponse<PredictionStatusResponse> {
        val result = predictionService.getPredictionStatus(jobId)
        return ApiResponse(
            success = true,
            message = "Prediction status retrieved",
            data = result
        )
    }

    @GetMapping("/predictions")
    suspend fun getPredictions(
        @CurrentTenant tenantId: String
    ): Flow<FarmerPrediction> {
        return predictionService.getPredictionHistory(tenantId)
    }
}

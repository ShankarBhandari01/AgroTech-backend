package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import org.springframework.stereotype.Component

@Component
class PredictUseCase(
    private val predictionService: PredictionService
) {
    suspend fun execute(tenantId: String, request: ColdstartPredictRequest): ColdstartPredictResponse {
        return predictionService.enqueueColdstartPrediction(tenantId, request)
    }
}

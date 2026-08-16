package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.contracts.prediction.FarmerPredictionQueue
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionJobResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface PredictionService : FarmerPredictionQueue {
    suspend fun checkMlServiceHealth(): Map<String, Boolean>
    suspend fun enqueueColdstartPrediction(tenantId: String, request: ColdstartPredictRequest): ColdstartPredictResponse
    suspend fun enqueueFarmerRiskPrediction(tenantId: String, farmerId: UUID, request: FarmerPredictRequest): PredictionJobResponse
    suspend fun enqueueCropHealthPrediction(tenantId: String, latitude: Double, longitude: Double): PredictionJobResponse
    suspend fun getPredictionStatus(jobId: String): PredictionStatusResponse
    suspend fun getPredictionHistory(tenantId: String): Flow<FarmerPrediction>
}

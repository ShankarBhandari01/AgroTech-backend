package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.contracts.prediction.FarmerPredictionQueue
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.dto.request.RiskBand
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

    /**
     * Past assessments for ONE farmer, newest first, filtered and paged.
     *
     * [tenantId] comes from the caller's JWT and is applied as a SQL predicate in addition to the
     * RLS policy on `farmer_predictions`, which is genuinely enforced (the app connects as the
     * non-superuser `agri_app`). Belt and braces on a cross-farmer disclosure path.
     */
    suspend fun getFarmerPredictionHistory(
        tenantId: String,
        farmerId: UUID,
        page: Int,
        limit: Int,
        riskBand: RiskBand?,
        taskType: String?
    ): PagedResponse<FarmerPrediction>
}

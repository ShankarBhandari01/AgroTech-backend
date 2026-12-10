package com.farmerxential.agri.modules.machinelearning.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.RiskBand
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionJobResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Machine Learning & Predictions", description = "AI vulnerability prediction, coldstart satellite coordinate inference, and status tracking")
@RequestMapping("/ml")
@PreAuthorize(Authz.DASHBOARD_READ)
interface PredictionApi {

    // SecurityConfig already permitAll()s this path — it is a liveness probe, not tenant data, and
    // reports one boolean about a downstream service. Without this override the interface-level
    // @PreAuthorize still applies and method security 403s every unauthenticated call, making the
    // allowlist entry a no-op.
    @Operation(summary = "Check FastAPI ML service readiness")
    @GetMapping("/health")
    @PreAuthorize("permitAll()")
    suspend fun mlHealth(): ApiResponse<Map<String, Boolean>>

    @Operation(summary = "Enqueue coldstart coordinate prediction job")
    @PostMapping("/coldstart/predict")
    @ResponseStatus(HttpStatus.ACCEPTED)
    suspend fun predictColdstart(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: ColdstartPredictRequest
    ): ApiResponse<ColdstartPredictResponse>

    @Operation(summary = "Enqueue farmer risk prediction job")
    @PostMapping("/farmers/{farmerId}/predict")
    // Running the ML risk assessment is gated on ML_RUN (dedicated ml:run permission, or farmers:manage
    // for now) — extension workers register & view farmers but don't trigger predictions.
    @PreAuthorize(Authz.ML_RUN)
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun predictFarmer(
        @CurrentTenant tenantId: String,
        @PathVariable farmerId: UUID,
        @RequestBody(required = false) request: FarmerPredictRequest?
    ): ApiResponse<PredictionJobResponse>

    @Operation(summary = "Enqueue a crop health inference job for a location")
    @GetMapping("/crop-health")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun getCropHealth(
        @CurrentTenant tenantId: String,
        @RequestParam latitude: Double,
        @RequestParam longitude: Double
    ): ApiResponse<PredictionJobResponse>

    @Operation(summary = "Get prediction job status and result")
    @GetMapping(path = ["/predict_status/{jobId}", "/predictions/status/{jobId}"])
    suspend fun getPredictionStatus(@PathVariable jobId: String): ApiResponse<PredictionStatusResponse>

    @Operation(summary = "Stream prediction history for tenant")
    @GetMapping("/predictions")
    suspend fun getPredictions(
        @CurrentTenant tenantId: String
    ): Flow<FarmerPrediction>

    @Operation(summary = "List one farmer's past risk assessments, newest first")
    @GetMapping("/farmers/{farmerId}/predictions")
    // Admin-only for now: a farmer's assessment history is a run of risk scores about one named
    // person, which is a heavier disclosure than the single current score the profile already
    // shows. Deliberately NARROWER than FARMERS_READ, which extension workers hold.
    @PreAuthorize(Authz.ML_HISTORY_READ)
    suspend fun getFarmerPredictions(
        @CurrentTenant tenantId: String,
        @PathVariable farmerId: UUID,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(required = false) riskBand: RiskBand?,
        @RequestParam(required = false) taskType: String?
    ): ApiResponse<PagedResponse<FarmerPrediction>>
}

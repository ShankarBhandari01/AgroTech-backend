package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.infra.queue.PredictionTaskProducer
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionJobResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.springframework.stereotype.Service
import java.util.UUID

interface PredictionService {
    suspend fun enqueueColdstartPrediction(tenantId: String, request: ColdstartPredictRequest): ColdstartPredictResponse
    suspend fun enqueueFarmerPrediction(tenantId: String, farmerId: UUID): String
    suspend fun enqueueFarmerRiskPrediction(tenantId: String, farmerId: UUID, request: FarmerPredictRequest): PredictionJobResponse
    suspend fun enqueueCropHealthPrediction(tenantId: String): PredictionJobResponse
    suspend fun getPredictionStatus(jobId: String): PredictionStatusResponse
    suspend fun getPredictionHistory(tenantId: String): Flow<FarmerPrediction>
}

@Service
class PredictionServiceImpl(
    private val predictionRepository: FarmerPredictionRepositoryPort,
    private val farmerRepository: FarmerRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val predictionTaskProducer: PredictionTaskProducer
) : PredictionService {

    override suspend fun enqueueColdstartPrediction(
        tenantId: String,
        request: ColdstartPredictRequest
    ): ColdstartPredictResponse {
        val entityId = "coldstart-${request.latitude}-${request.longitude}"
        val inputJson =
            "{\"latitude\":${request.latitude},\"longitude\":${request.longitude},\"state\":\"${request.state ?: ""}\",\"cropType\":\"${request.cropType ?: ""}\"}"

        val jobId = enqueueJob(
            tenantId = tenantId,
            taskType = MLTaskType.COLDSTART_COORDINATES.name,
            entityType = "COORDINATE",
            entityId = entityId,
            farmerId = null,
            inputJson = inputJson
        )

        return ColdstartPredictResponse(
            jobId = jobId,
            status = "processing",
            message = "Coldstart coordinate analysis submitted"
        )
    }

    // Fired once, fire-and-forget, right after a farmer profile is created (mirrors Nest's
    // predictionProducer.enqueuePrediction({ farmerId }) call in RegisterUserUseCase).
    override suspend fun enqueueFarmerPrediction(tenantId: String, farmerId: UUID): String {
        return enqueueJob(
            tenantId = tenantId,
            taskType = MLTaskType.FARMER_CROP_VULNERABILITY.name,
            entityType = "FARMER",
            entityId = farmerId.toString(),
            farmerId = farmerId,
            inputJson = "{\"farmerId\":\"$farmerId\"}"
        )
    }

    // Mirrors Nest's POST /ml/farmers/:farmerId/predict — an explicit, on-demand risk prediction
    // for an existing farmer, distinct from enqueueFarmerPrediction's automatic one fired at
    // registration time (different taskType, so PredictionQueueConsumer can tell them apart).
    override suspend fun enqueueFarmerRiskPrediction(
        tenantId: String,
        farmerId: UUID,
        request: FarmerPredictRequest
    ): PredictionJobResponse {
        farmerRepository.findByUserId(farmerId)
            ?: throw IllegalArgumentException("Farmer not found with ID: $farmerId")

        val inputJson = buildString {
            append("{\"farmerId\":\"$farmerId\"")
            request.modelName?.let { append(",\"modelName\":\"$it\"") }
            request.modelAlias?.let { append(",\"modelAlias\":\"$it\"") }
            append("}")
        }

        val jobId = enqueueJob(
            tenantId = tenantId,
            taskType = MLTaskType.FARMER_RISK.name,
            entityType = "FARMER",
            entityId = farmerId.toString(),
            farmerId = farmerId,
            inputJson = inputJson
        )

        return PredictionJobResponse(jobId = jobId)
    }

    // Mirrors Nest's PredictUseCase.executeCropHealth() — a system-wide job, not scoped to any
    // real farmer (farmerId is the literal string "system-crop-health", not a UUID). Unlike
    // Nest, this app is genuinely multi-tenant everywhere else (every other job carries a real
    // tenant), so — deliberately, a decision worth flagging rather than blindly matching Nest 1:1
    // — this still resolves and stores a real tenantId rather than leaving the job untenanted,
    // since FarmerPrediction.tenantId and the rest of the queue/consumer pipeline assume
    // tenant context is always present.
    override suspend fun enqueueCropHealthPrediction(tenantId: String): PredictionJobResponse {
        val jobId = enqueueJob(
            tenantId = tenantId,
            taskType = MLTaskType.CROP_HEALTH.name,
            entityType = "SYSTEM",
            entityId = SYSTEM_CROP_HEALTH_ENTITY_ID,
            farmerId = null,
            inputJson = "{}"
        )
        return PredictionJobResponse(jobId = jobId)
    }

    override suspend fun getPredictionStatus(jobId: String): PredictionStatusResponse {
        val predictionId = try {
            UUID.fromString(jobId)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid job ID: $jobId")
        }
        val prediction = predictionRepository.findById(predictionId)
            ?: throw IllegalArgumentException("Prediction job not found: $jobId")

        return PredictionStatusResponse(
            jobId = jobId,
            status = prediction.status,
            result = prediction.result,
            errorMessage = prediction.errorMessage
        )
    }

    override suspend fun getPredictionHistory(tenantId: String): Flow<FarmerPrediction> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyFlow()
        return predictionRepository.findAllByTenantId(tenantUuid)
    }

    // The predictionId (jobId) is what PredictionQueueConsumer uses to find and update this row
    // once the real ML result comes back — shared by every enqueue path above.
    private suspend fun enqueueJob(
        tenantId: String,
        taskType: String,
        entityType: String,
        entityId: String,
        farmerId: UUID?,
        inputJson: String
    ): String {
        val tenantUuid = tenantResolver.resolve(tenantId)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantId")

        val prediction = FarmerPrediction(
            taskType = taskType,
            entityType = entityType,
            entityId = entityId,
            tenantId = tenantUuid,
            farmerId = farmerId,
            status = PredictionStatus.QUEUED.dbValue,
            input = Json.of(inputJson)
        )

        val saved = predictionRepository.save(prediction)
        val jobId = saved.id?.toString() ?: entityId

        predictionTaskProducer.publishPredictionJob(
            jobId = jobId,
            tenantId = tenantId,
            taskType = taskType,
            payload = inputJson
        )

        return jobId
    }

    companion object {
        private const val SYSTEM_CROP_HEALTH_ENTITY_ID = "system-crop-health"
    }
}

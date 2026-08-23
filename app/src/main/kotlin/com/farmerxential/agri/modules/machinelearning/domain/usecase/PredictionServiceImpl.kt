package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.infra.queue.PredictionTaskPublisher
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionJobResponse
import com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.machinelearning.dto.request.RiskBand
import com.fasterxml.jackson.databind.ObjectMapper
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID
import com.farmerxential.agri.infra.ml.FastApiMlClient

@Service
class PredictionServiceImpl(
    private val predictionRepository: FarmerPredictionRepositoryPort,
    private val farmerRepository: FarmerRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val predictionTaskPublisher: PredictionTaskPublisher,
    private val mlClient: FastApiMlClient
) : PredictionService {

    override suspend fun checkMlServiceHealth(): Map<String, Boolean> {
        val available = try {
            val healthMap = mlClient.getHealth()
            val status = healthMap["status"]?.lowercase() ?: "unavailable"
            status != "unavailable" && status != "down" && status != "fallback"
        } catch (e: Exception) {
            false
        }
        return mapOf("available" to available)
    }

    override suspend fun enqueueColdstartPrediction(
        tenantId: String,
        request: ColdstartPredictRequest
    ): ColdstartPredictResponse {
        val entityId = "coldstart-${request.latitude}-${request.longitude}"
        val inputJson = json(
            "latitude" to request.latitude,
            "longitude" to request.longitude,
            "state" to (request.state ?: ""),
            "cropType" to (request.cropType ?: "")
        )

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
            inputJson = json("farmerId" to farmerId.toString())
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
        val farmer = farmerRepository.findByUserId(farmerId) ?: farmerRepository.findById(farmerId)
            ?: throw IllegalArgumentException("Farmer not found with ID: $farmerId")

        val inputJson = json(
            "farmerId" to farmerId.toString(),
            "modelName" to request.modelName,
            "modelAlias" to request.modelAlias
        )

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


    // Coordinate-scoped since the ML endpoint became a real measurement: it computes a Crop Health
    // Index from Sentinel-2 against the field's own 12-month history, so it has to know which field.
    // Previously "system-wide" with an empty payload, which worked only because the endpoint
    // returned random numbers.
    override suspend fun enqueueCropHealthPrediction(
        tenantId: String,
        latitude: Double,
        longitude: Double
    ): PredictionJobResponse {
        require(latitude in -90.0..90.0) { "Latitude must be between -90 and 90" }
        require(longitude in -180.0..180.0) { "Longitude must be between -180 and 180" }

        val jobId = enqueueJob(
            tenantId = tenantId,
            taskType = MLTaskType.CROP_HEALTH.name,
            entityType = "COORDINATE",
            entityId = "crop-health-$latitude-$longitude",
            farmerId = null,
            inputJson = json("latitude" to latitude, "longitude" to longitude)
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

    // The id is whatever the caller ran the assessment against — enqueueFarmerRiskPrediction stores
    // the path param verbatim as `farmerId`, so the same id round-trips here.
    override suspend fun getFarmerPredictionHistory(
        tenantId: String,
        farmerId: UUID,
        page: Int,
        limit: Int,
        riskBand: RiskBand?,
        taskType: String?
    ): PagedResponse<FarmerPrediction> {
        val tenantUuid = tenantResolver.resolve(tenantId)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantId")

        // Clamped rather than validated-and-rejected: a bad page size is a caller mistake, not a
        // reason to fail a read. The upper bound is what stops `?limit=100000` becoming a way to
        // pull an entire history in one request.
        val safePage = page.coerceAtLeast(0)
        val safeLimit = limit.coerceIn(1, MAX_HISTORY_PAGE_SIZE)

        val total = predictionRepository.countByFarmerFiltered(
            farmerId, tenantUuid, taskType, riskBand?.min, riskBand?.max
        )
        val rows = predictionRepository.findByFarmerFiltered(
            farmerId, tenantUuid, taskType, riskBand?.min, riskBand?.max,
            limit = safeLimit, offset = safePage * safeLimit
        ).toList()

        return PagedResponse(data = rows, page = safePage, limit = safeLimit, total = total)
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

        predictionTaskPublisher.publishPredictionJob(
            jobId = jobId,
            tenantId = tenantId,
            taskType = taskType,
            payload = inputJson
        )

        return jobId
    }


    private companion object {
        /** One farmer's history is short; this only exists so `?limit=` cannot ask for all of it. */
        const val MAX_HISTORY_PAGE_SIZE = 100
    }
}

private val PAYLOAD_MAPPER = ObjectMapper()

/**
 * Every enqueue path stores its payload as jsonb and republishes the same string to the queue, so it
 * has to be valid JSON. Hand-concatenation was not: a quote or backslash in `state`, `cropType` or
 * `modelName` produced a malformed document the insert rejected. Null values are dropped, which is
 * what the old `?.let { append(...) }` did.
 */
private fun json(vararg fields: Pair<String, Any?>): String =
    PAYLOAD_MAPPER.writeValueAsString(fields.toMap().filterValues { it != null })

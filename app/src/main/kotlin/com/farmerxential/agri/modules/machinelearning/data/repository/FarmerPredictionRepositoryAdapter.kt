package com.farmerxential.agri.modules.machinelearning.data.repository

import com.farmerxential.agri.modules.machinelearning.data.entity.FarmerPredictionEntity
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.UUID

@Component
class FarmerPredictionRepositoryAdapter(
    private val repository: FarmerPredictionR2dbcRepository
) : FarmerPredictionRepositoryPort {

    override suspend fun findById(id: UUID): FarmerPrediction? = repository.findById(id)?.toDomain()

    override suspend fun save(prediction: FarmerPrediction): FarmerPrediction = repository.save(prediction.toEntity()).toDomain()

    override fun findAllByTenantId(tenantId: UUID): Flow<FarmerPrediction> =
        repository.findAllByTenantId(tenantId).map { it.toDomain() }

    override fun findByFarmerFiltered(
        farmerId: UUID,
        tenantId: UUID,
        taskType: String?,
        minRisk: Double?,
        maxRisk: Double?,
        limit: Int,
        offset: Int
    ): Flow<FarmerPrediction> =
        repository.findByFarmerFiltered(farmerId, tenantId, taskType, minRisk, maxRisk, limit, offset).map { it.toDomain() }

    override suspend fun countByFarmerFiltered(
        farmerId: UUID,
        tenantId: UUID,
        taskType: String?,
        minRisk: Double?,
        maxRisk: Double?
    ): Long = repository.countByFarmerFiltered(farmerId, tenantId, taskType, minRisk, maxRisk)

    override fun findByTenantAndStatus(tenantId: UUID, status: String, limit: Int, offset: Int): Flow<FarmerPrediction> =
        repository.findByTenantAndStatus(tenantId, status, limit, offset).map { it.toDomain() }

    override suspend fun averageConfidenceByTenant(tenantId: UUID): Double? = repository.averageConfidenceByTenant(tenantId)

    private fun FarmerPredictionEntity.toDomain() = FarmerPrediction(
        id = id, taskType = taskType, entityType = entityType, entityId = entityId, tenantId = tenantId,
        farmerId = farmerId, modelVersion = modelVersion, status = status, result = result, input = input,
        confidence = confidence, executionTimeMs = executionTimeMs, errorMessage = errorMessage,
        createdAt = createdAt, updatedAt = updatedAt
    )

    private fun FarmerPrediction.toEntity() = FarmerPredictionEntity(
        id = id, taskType = taskType, entityType = entityType, entityId = entityId, tenantId = tenantId,
        farmerId = farmerId, modelVersion = modelVersion, status = status, result = result, input = input,
        confidence = confidence, executionTimeMs = executionTimeMs, errorMessage = errorMessage,
        createdAt = createdAt, updatedAt = updatedAt
    )

    override suspend fun failStranded(cutoff: LocalDateTime, reason: String): Long =
        repository.failStranded(cutoff, reason)
}

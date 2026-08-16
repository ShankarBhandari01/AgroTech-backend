package com.farmerxential.agri.modules.machinelearning.domain.port

import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface FarmerPredictionRepositoryPort {
    suspend fun findById(id: UUID): FarmerPrediction?
    suspend fun save(prediction: FarmerPrediction): FarmerPrediction
    fun findAllByTenantId(tenantId: UUID): Flow<FarmerPrediction>
    fun findByFarmerId(farmerId: UUID): Flow<FarmerPrediction>
    fun findByTenantAndStatus(tenantId: UUID, status: String, limit: Int, offset: Int): Flow<FarmerPrediction>
    suspend fun averageConfidenceByTenant(tenantId: UUID): Double?
}

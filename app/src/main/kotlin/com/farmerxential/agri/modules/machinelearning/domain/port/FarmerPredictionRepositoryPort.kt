package com.farmerxential.agri.modules.machinelearning.domain.port

import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime
import java.util.UUID

interface FarmerPredictionRepositoryPort {
    suspend fun findById(id: UUID): FarmerPrediction?
    suspend fun save(prediction: FarmerPrediction): FarmerPrediction
    fun findAllByTenantId(tenantId: UUID): Flow<FarmerPrediction>
    fun findByFarmerId(farmerId: UUID): Flow<FarmerPrediction>
    fun findByTenantAndStatus(tenantId: UUID, status: String, limit: Int, offset: Int): Flow<FarmerPrediction>
    suspend fun averageConfidenceByTenant(tenantId: UUID): Double?

    /**
     * Move every non-terminal row last touched before [cutoff] to `failed`, across all tenants.
     *
     * @return how many were stranded. Callers run this under platform scope; without it RLS scopes
     *         the statement to a single tenant and it silently reports zero.
     */
    suspend fun failStranded(cutoff: LocalDateTime, reason: String): Long
}

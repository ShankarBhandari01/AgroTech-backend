package com.farmerxential.agri.modules.machinelearning.domain.port

import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime
import java.util.UUID

interface FarmerPredictionRepositoryPort {
    suspend fun findById(id: UUID): FarmerPrediction?
    suspend fun save(prediction: FarmerPrediction): FarmerPrediction
    fun findAllByTenantId(tenantId: UUID): Flow<FarmerPrediction>
    /**
     * One farmer's history, newest first. Nulls mean "no filter"; see the repository for the SQL.
     * [tenantId] is passed explicitly rather than left to RLS alone. The policy does enforce it,
     * but `app_platform_scope()` opens the policy up, and a history list must stay one farmer's
     * even then.
     */
    fun findByFarmerFiltered(
        farmerId: UUID,
        tenantId: UUID,
        taskType: String?,
        minRisk: Double?,
        maxRisk: Double?,
        limit: Int,
        offset: Int
    ): Flow<FarmerPrediction>

    /** Total matching [findByFarmerFiltered] under the same filters, for the page count. */
    suspend fun countByFarmerFiltered(
        farmerId: UUID,
        tenantId: UUID,
        taskType: String?,
        minRisk: Double?,
        maxRisk: Double?
    ): Long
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

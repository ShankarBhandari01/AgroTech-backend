package com.farmerxential.agri.modules.farmers.domain.port

import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface FarmerRepositoryPort {
    suspend fun findByUserId(userId: UUID): Farmer?
    suspend fun findById(id: UUID): Farmer?
    fun findRankedFarmersByTenant(tenantId: UUID, limit: Int, offset: Int): Flow<Farmer>
    suspend fun countByTenantId(tenantId: UUID): Long
    suspend fun countHighRiskByTenant(tenantId: UUID, threshold: Double): Long
    fun findFilteredRankedFarmers(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        limit: Int,
        offset: Int
    ): Flow<Farmer>
    suspend fun countFilteredRankedFarmers(tenantId: UUID, lga: String?, verificationStatus: String?, minRiskScore: Double?): Long
    suspend fun create(farmer: Farmer): Farmer
    suspend fun update(farmer: Farmer): Farmer
    suspend fun deleteByUserId(userId: UUID)
}

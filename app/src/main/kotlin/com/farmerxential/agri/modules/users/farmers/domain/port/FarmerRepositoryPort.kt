package com.farmerxential.agri.modules.users.farmers.domain.port

import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerRow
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
    fun findFilteredRankedFarmersWithUser(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        createdBy: UUID?,
        limit: Int,
        offset: Int
    ): Flow<RankedFarmerRow>
    suspend fun countFilteredRankedFarmers(tenantId: UUID, lga: String?, verificationStatus: String?, minRiskScore: Double?, createdBy: UUID?): Long
    suspend fun create(farmer: Farmer): Farmer
    suspend fun update(farmer: Farmer): Farmer
    suspend fun deleteByUserId(userId: UUID)
}

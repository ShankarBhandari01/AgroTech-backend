package com.farmerxential.agri.modules.farmers.data.repository

import com.farmerxential.agri.modules.farmers.data.entity.FarmerProfileEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmerR2dbcRepository : CoroutineCrudRepository<FarmerProfileEntity, UUID> {

    suspend fun findByUserId(userId: UUID): FarmerProfileEntity?

    @Query("""
        SELECT * FROM farmer_profiles
        WHERE tenant_id = :tenantId
        ORDER BY vulnerability_score DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findRankedFarmersByTenant(tenantId: UUID, limit: Int, offset: Int): Flow<FarmerProfileEntity>

    suspend fun countByTenantId(tenantId: UUID): Long

    @Query("""
        SELECT COUNT(*) FROM farmer_profiles
        WHERE tenant_id = :tenantId AND vulnerability_score >= :threshold
    """)
    suspend fun countHighRiskByTenant(tenantId: UUID, threshold: Double): Long

    @Query("""
        SELECT * FROM farmer_profiles
        WHERE tenant_id = :tenantId
          AND (:lga IS NULL OR lga = :lga)
          AND (:verificationStatus IS NULL OR verification_status = :verificationStatus)
          AND (:minRiskScore IS NULL OR vulnerability_score >= :minRiskScore)
        ORDER BY vulnerability_score DESC
        LIMIT :limit OFFSET :offset
    """)
    fun findFilteredRankedFarmers(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        limit: Int,
        offset: Int
    ): Flow<FarmerProfileEntity>

    @Query("""
        SELECT COUNT(*) FROM farmer_profiles
        WHERE tenant_id = :tenantId
          AND (:lga IS NULL OR lga = :lga)
          AND (:verificationStatus IS NULL OR verification_status = :verificationStatus)
          AND (:minRiskScore IS NULL OR vulnerability_score >= :minRiskScore)
    """)
    suspend fun countFilteredRankedFarmers(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?
    ): Long
}

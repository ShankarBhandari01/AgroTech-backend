package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.modules.users.farmers.data.entity.FarmerProfileEntity
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class FarmerRepositoryAdapter(
    private val repository: FarmerR2dbcRepository
) : FarmerRepositoryPort {

    override suspend fun findByUserId(userId: UUID): Farmer? = repository.findByUserId(userId)?.toDomain()

    override suspend fun findById(id: UUID): Farmer? = repository.findById(id)?.toDomain()

    override fun findRankedFarmersByTenant(tenantId: UUID, limit: Int, offset: Int): Flow<Farmer> =
        repository.findRankedFarmersByTenant(tenantId, limit, offset).map { it.toDomain() }

    override suspend fun countByTenantId(tenantId: UUID): Long = repository.countByTenantId(tenantId)

    override suspend fun countHighRiskByTenant(tenantId: UUID, threshold: Double): Long =
        repository.countHighRiskByTenant(tenantId, threshold)

    override fun findFilteredRankedFarmers(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        limit: Int,
        offset: Int
    ): Flow<Farmer> = repository.findFilteredRankedFarmers(tenantId, lga, verificationStatus, minRiskScore, limit, offset)
        .map { it.toDomain() }

    override fun findFilteredRankedFarmersWithUser(
        tenantId: UUID,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        createdBy: UUID?,
        limit: Int,
        offset: Int
    ) = repository.findFilteredRankedFarmersWithUser(tenantId, lga, verificationStatus, minRiskScore, createdBy, limit, offset)

    override suspend fun countFilteredRankedFarmers(tenantId: UUID, lga: String?, verificationStatus: String?, minRiskScore: Double?, createdBy: UUID?): Long =
        repository.countFilteredRankedFarmers(tenantId, lga, verificationStatus, minRiskScore, createdBy)

    override suspend fun create(farmer: Farmer): Farmer =
        repository.save(farmer.toEntity().apply { isNewProfile = true }).toDomain()

    override suspend fun update(farmer: Farmer): Farmer = repository.save(farmer.toEntity()).toDomain()

    override suspend fun deleteByUserId(userId: UUID) {
        val existing = repository.findByUserId(userId) ?: return
        repository.delete(existing)
    }

    private fun FarmerProfileEntity.toDomain() = Farmer(
        userId = userId, tenantId = tenantId, profilePicture = profilePicture, nin = nin,
        gender = gender, dateOfBirth = dateOfBirth, householdSize = householdSize, dependents = dependents,
        educationLevel = educationLevel,
        incomeBand = incomeBand, shocksExperienced = shocksExperienced?.asString(), supportReceived = supportReceived,
        marketAccess = marketAccess, distanceToMarket = distanceToMarket, vulnerabilityScore = vulnerabilityScore,
        verificationStatus = verificationStatus, rejectionReason = rejectionReason, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun Farmer.toEntity() = FarmerProfileEntity(
        userId = userId, tenantId = tenantId, profilePicture = profilePicture, nin = nin,
        gender = gender, dateOfBirth = dateOfBirth, householdSize = householdSize, dependents = dependents,
        educationLevel = educationLevel,
        incomeBand = incomeBand, shocksExperienced = shocksExperienced?.let { Json.of(it) }, supportReceived = supportReceived,
        marketAccess = marketAccess, distanceToMarket = distanceToMarket, vulnerabilityScore = vulnerabilityScore,
        verificationStatus = verificationStatus, rejectionReason = rejectionReason, createdAt = createdAt, updatedAt = updatedAt
    )
}

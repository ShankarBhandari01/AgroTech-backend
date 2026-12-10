package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.dto.response.FarmerReviewRequestRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class FarmerReviewRepositoryAdapter(
    private val repository: FarmerReviewRequestR2dbcRepository
) : FarmerReviewRepositoryPort {

    // Row counts become booleans HERE rather than leaking to callers. "0 rows" is an R2DBC fact;
    // "there was already one open" is the domain fact, and the port promises the second.
    override suspend fun open(tenantId: UUID, farmerId: UUID, submittedBy: UUID?): Boolean =
        repository.openIfNoneOpen(tenantId, farmerId, submittedBy) > 0

    override suspend fun close(
        farmerId: UUID,
        status: String,
        rejectionReason: String?,
        reviewedBy: UUID?
    ): Boolean = repository.closeOpen(farmerId, status, rejectionReason, reviewedBy) > 0

    override suspend fun findLatestByFarmer(farmerId: UUID): FarmerReviewRequest? =
        repository.findLatestByFarmer(farmerId)?.toDomain()

    override fun findAllByFarmer(farmerId: UUID, limit: Int): Flow<FarmerReviewRequest> =
        repository.findAllByFarmer(farmerId, limit).map { it.toDomain() }

    override fun findBySubmitter(
        submittedBy: UUID,
        status: String?,
        limit: Int,
        offset: Int
    ): Flow<FarmerReviewRequest> =
        repository.findBySubmitter(submittedBy, status, limit, offset).map { it.toDomain() }

    override suspend fun countBySubmitter(submittedBy: UUID, status: String?): Long =
        repository.countBySubmitter(submittedBy, status)

    /**
     * The name fallback lives here, once. A farmer with no name on file is a data problem, not a
     * reason for every caller to repeat the same null dance — and "The farmer" reads correctly in
     * both the notification body and the worker's list.
     */
    private fun FarmerReviewRequestRow.toDomain() = FarmerReviewRequest(
        id = id,
        tenantId = tenantId,
        farmerId = farmerId,
        farmerName = farmerName ?: "The farmer",
        submittedBy = submittedBy,
        status = status,
        rejectionReason = rejectionReason,
        reviewedBy = reviewedBy,
        reviewedAt = reviewedAt,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

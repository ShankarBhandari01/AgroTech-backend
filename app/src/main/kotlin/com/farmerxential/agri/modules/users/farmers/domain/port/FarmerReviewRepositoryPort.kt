package com.farmerxential.agri.modules.users.farmers.domain.port

import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * The review queue: farmers put forward for verification, and what happened to each.
 *
 * Separate from [FarmerRepositoryPort] because it answers a different question. That port is the
 * farmer aggregate's — load, rank, update a profile. This one owns `farmer_review_requests`, whose
 * rows outlive any single value of `farmer_profiles.verification_status` and know things the
 * profile does not: who submitted the farmer, who decided, and when.
 */
interface FarmerReviewRepositoryPort {

    /**
     * Puts [farmerId] in the queue. Idempotent — a farmer already awaiting review stays as they
     * are, and this reports false rather than raising.
     *
     * @param submittedBy the worker registering the farmer, or null if nobody did (self-service).
     * @return true if a request was opened, false if one was already open.
     */
    suspend fun open(tenantId: UUID, farmerId: UUID, submittedBy: UUID?): Boolean

    /**
     * Records the decision on [farmerId]'s open request, if one is open.
     *
     * @return true if a request was closed, false if there was nothing open — which is the normal
     *         outcome for a replayed decision, not an error.
     */
    suspend fun close(farmerId: UUID, status: String, rejectionReason: String?, reviewedBy: UUID?): Boolean

    /** The most recent request for one farmer, whatever its state, or null if there is none. */
    suspend fun findLatestByFarmer(farmerId: UUID): FarmerReviewRequest?

    /** Every review this farmer has been through, newest first, capped at [limit]. */
    fun findAllByFarmer(farmerId: UUID, limit: Int): Flow<FarmerReviewRequest>

    /** One worker's submissions, newest first. [status] null means every state. */
    fun findBySubmitter(submittedBy: UUID, status: String?, limit: Int, offset: Int): Flow<FarmerReviewRequest>

    suspend fun countBySubmitter(submittedBy: UUID, status: String?): Long
}

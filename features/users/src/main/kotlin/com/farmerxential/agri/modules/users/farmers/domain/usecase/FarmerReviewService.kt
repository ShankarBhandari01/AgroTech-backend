package com.farmerxential.agri.modules.users.farmers.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import java.util.UUID

interface FarmerReviewService {

    /**
     * The farmers [submittedBy] put forward for verification, newest first.
     *
     * Always scoped to one submitter, and the controller passes the CALLER's own id — there is no
     * "all submissions" arm on purpose. A worker seeing another worker's queue is the same leak
     * FarmerReviewDecided's per-user targeting exists to prevent, and reviewers already have the
     * whole pending queue through GET /farmers/pagination?verificationStatus=PENDING.
     *
     * @param status one of [com.farmerxential.agri.core.enums.FarmerVerificationStatus], or null
     *               for every state.
     */
    suspend fun listSubmissions(
        submittedBy: UUID,
        status: String? = null,
        page: Int = 1,
        limit: Int = 20
    ): PagedResponse<FarmerReviewRequest>
}

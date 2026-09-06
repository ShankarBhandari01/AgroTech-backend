package com.farmerxential.agri.modules.users.farmers.domain.usecase.impl

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerReviewService
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import org.springframework.http.HttpStatus
import java.util.UUID

@Service
class FarmerReviewServiceImpl(
    private val reviewRequests: FarmerReviewRepositoryPort
) : FarmerReviewService {

    override suspend fun listSubmissions(
        submittedBy: UUID,
        status: String?,
        page: Int,
        limit: Int
    ): PagedResponse<FarmerReviewRequest> {
        // Rejected here rather than passed to SQL that would simply match nothing: a typo'd filter
        // returning an empty page looks identical to "you have submitted nothing", and a worker
        // would believe it.
        val filter = status?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.also {
            if (FarmerVerificationStatus.entries.none { s -> s.name == it }) {
                throw ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unknown status '$status'. Expected one of ${FarmerVerificationStatus.entries.joinToString()}."
                )
            }
        }

        val offset = paginationOffset(page, limit)
        val rows = reviewRequests.findBySubmitter(submittedBy, filter, limit, offset).toList()
        val total = reviewRequests.countBySubmitter(submittedBy, filter)
        return PagedResponse(rows, page, limit, total)
    }
}

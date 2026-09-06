package com.farmerxential.agri.modules.users.farmers.domain.usecase.impl

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.media.domain.model.MediaOwner
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerReviewService
import kotlinx.coroutines.flow.toList
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import org.springframework.http.HttpStatus
import java.util.UUID

@Service
class FarmerReviewServiceImpl(
    private val reviewRequests: FarmerReviewRepositoryPort,
    private val media: UploadedMediaRepositoryPort
) : FarmerReviewService {

    private val logger = LoggerFactory.getLogger(FarmerReviewServiceImpl::class.java)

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
        return PagedResponse(withPhotoVerdicts(rows), page, limit, total)
    }

    /**
     * Attaches each request's photo-authenticity verdict.
     *
     * One batched lookup for the page rather than a query per row — the same N+1 the rest of this
     * module is careful about. Done here rather than joined into the request query because the
     * verdict belongs to the media feature: joining `uploaded_media` into a farmers query would put
     * one module's column list inside another module's SQL, and the port already answers exactly
     * this question.
     *
     * Enrichment failures are swallowed. A reviewer seeing the queue without the photo column is a
     * degraded screen; a reviewer seeing an error page instead of the queue cannot work at all.
     */
    private suspend fun withPhotoVerdicts(rows: List<FarmerReviewRequest>): List<FarmerReviewRequest> {
        if (rows.isEmpty()) return rows
        val verdicts = runCatching {
            media.worstAuthenticityByEntity(MediaOwner.USER, rows.map { it.farmerId }.distinct())
        }.getOrElse {
            logger.warn("Could not read photo verdicts for the review queue: ${it.message}")
            return rows
        }

        return rows.map { row ->
            val verdict = verdicts[row.farmerId] ?: return@map row
            row.copy(
                photoAuthenticity = verdict.first.name,
                photoAuthenticityReasons = verdict.second.map { it.name }
            )
        }
    }
}

package com.farmerxential.agri.modules.users.farmers.domain.usecase

import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.notifications.FarmerReviewDecided
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Tells the extension worker who submitted a farmer how the review went.
 *
 * ## Why this is its own use case and not a line in FarmerServiceImpl
 *
 * `FarmerServiceImpl.updateVerificationStatus` is `@Transactional`, and [NotificationDispatcher]'s
 * rule is that dispatch happens from the CALLER of a transactional method, never inside it — the
 * reactive AFTER_COMMIT hook does not fire, so a notification written inside would go out for a
 * decision a rollback could still undo. Something outside that method has to do it, and a use case
 * is that something without making the controller assemble an event.
 *
 * It re-reads the request rather than taking the decision as arguments. That is the point: by the
 * time this runs the transaction has committed, so the row it reads is the decision that actually
 * stuck, and it already carries the submitter and the farmer's name.
 */
@Component
class NotifyFarmerReviewOutcomeUseCase(
    private val reviewRequests: FarmerReviewRepositoryPort,
    private val notificationDispatcher: NotificationDispatcher
) {
    private val logger = LoggerFactory.getLogger(NotifyFarmerReviewOutcomeUseCase::class.java)

    suspend fun execute(farmerId: UUID) {
        val request = reviewRequests.findLatestByFarmer(farmerId) ?: return

        // Still open — an edit that put the farmer back in the queue, not a decision. The reviewers
        // hear about that through FarmerPendingReview; the worker has nothing to be told yet.
        if (request.status == FarmerVerificationStatus.PENDING.name) return

        // Nobody put this farmer forward (self-registration, or a V52 backfill row for a farmer
        // whose creator was already gone), so nobody is waiting on the answer.
        val workerId = request.submittedBy ?: return

        // Best-effort, exactly like the audit row in updateVerificationStatus: a farmer's approval
        // must not fail because the person who submitted them could not be told about it.
        runCatching {
            notificationDispatcher.dispatch(
                FarmerReviewDecided(
                    tenantId = request.tenantId,
                    farmerId = request.farmerId,
                    farmerName = request.farmerName,
                    status = request.status,
                    reason = request.rejectionReason,
                    workerId = workerId
                )
            )
        }.onFailure {
            logger.warn("Failed to notify $workerId of farmer $farmerId's review outcome: ${it.message}")
        }
    }
}

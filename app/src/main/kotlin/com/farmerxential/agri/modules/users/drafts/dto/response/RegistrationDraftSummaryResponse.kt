package com.farmerxential.agri.modules.users.drafts.dto.response

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import java.time.OffsetDateTime
import java.util.UUID

/**
 * A row in the drafts list. No payload: the list exists to choose between drafts, and sending every
 * unfinished form to render a list would ship a NIN and a phone number per row for no reason.
 */
data class RegistrationDraftSummaryResponse(
    val id: UUID,
    val label: String,
    val currentStep: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
) {
    companion object {
        fun from(summary: RegistrationDraftSummary) = RegistrationDraftSummaryResponse(
            id = summary.id,
            label = summary.label,
            currentStep = summary.currentStep,
            updatedAt = summary.updatedAt,
            expiresAt = summary.expiresAt
        )
    }
}

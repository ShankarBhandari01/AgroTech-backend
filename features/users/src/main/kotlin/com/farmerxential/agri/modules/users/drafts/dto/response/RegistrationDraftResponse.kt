package com.farmerxential.agri.modules.users.drafts.dto.response

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Everything needed to put the form back exactly as it was left: the payload, the step, and the
 * version the next save must quote.
 */
data class RegistrationDraftResponse(
    val id: UUID,
    val payload: String,
    val currentStep: Int,
    val version: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
) {
    companion object {
        fun from(draft: RegistrationDraft) = RegistrationDraftResponse(
            id = draft.id,
            payload = draft.payload,
            currentStep = draft.currentStep,
            version = draft.version,
            updatedAt = draft.updatedAt,
            expiresAt = draft.expiresAt
        )
    }
}

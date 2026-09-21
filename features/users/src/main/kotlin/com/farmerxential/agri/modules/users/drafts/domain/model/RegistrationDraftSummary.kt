package com.farmerxential.agri.modules.users.drafts.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/** A row in the drafts list. Deliberately without the payload — a list of forms is not a list view. */
data class RegistrationDraftSummary(
    val id: UUID,
    val label: String,
    val currentStep: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
)

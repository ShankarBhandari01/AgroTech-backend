package com.farmerxential.agri.modules.users.drafts.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * An unfinished farmer registration.
 *
 * [payload] is the form's own JSON, carried as a string: this layer never interprets it, and parsing
 * it here would mean the domain had an opinion about a shape only the client owns. The one place
 * anything looks inside is the service's media-key extraction, and only so an uploaded photo
 * outlives the staging sweep.
 */
data class RegistrationDraft(
    val id: UUID,
    val tenantId: UUID,
    val createdBy: UUID,
    val payload: String,
    val currentStep: Int,
    val version: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
)

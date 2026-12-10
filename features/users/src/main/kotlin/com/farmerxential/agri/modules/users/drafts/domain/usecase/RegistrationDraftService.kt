package com.farmerxential.agri.modules.users.drafts.domain.usecase

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import java.util.UUID

/**
 * Save and resume an in-progress farmer registration.
 *
 * Every method takes the caller's own id: RLS scopes rows to the tenant, and this is what scopes
 * them to the person. A draft holds an unverified NIN and phone number before anyone has checked
 * them, so it is not colleague-readable.
 */
interface RegistrationDraftService {
    suspend fun create(tenantIdHeader: String, ownerId: UUID, payload: String, currentStep: Int): RegistrationDraft

    suspend fun save(
        tenantIdHeader: String,
        ownerId: UUID,
        id: UUID,
        payload: String,
        currentStep: Int,
        expectedVersion: Int
    ): RegistrationDraft

    suspend fun get(tenantIdHeader: String, ownerId: UUID, id: UUID): RegistrationDraft

    suspend fun list(tenantIdHeader: String, ownerId: UUID): List<RegistrationDraftSummary>

    suspend fun delete(tenantIdHeader: String, ownerId: UUID, id: UUID)
}

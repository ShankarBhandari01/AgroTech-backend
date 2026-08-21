package com.farmerxential.agri.modules.users.drafts.domain.port

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Every method takes both the tenant and the owner. RLS already scopes rows to the tenant; the
 * `created_by` predicate is what scopes them to the person, which RLS cannot express — and a draft
 * holds an unverified NIN and phone number, so it is not colleague-readable.
 */
interface RegistrationDraftRepositoryPort {
    /**
     * Takes what the caller actually knows. A [RegistrationDraft] argument would need an id, an
     * updatedAt and an expiresAt invented on the JVM only for the database to overwrite all three —
     * and a fabricated instant that briefly looks authoritative is how a caller ends up trusting it.
     */
    suspend fun create(
        tenantId: UUID,
        createdBy: UUID,
        payload: String,
        currentStep: Int
    ): RegistrationDraft

    /** Null when the version was stale, or the row is absent, or it is not the caller's. */
    suspend fun update(
        id: UUID,
        tenantId: UUID,
        createdBy: UUID,
        payload: String,
        currentStep: Int,
        expectedVersion: Int
    ): RegistrationDraft?

    suspend fun findOwned(id: UUID, tenantId: UUID, createdBy: UUID): RegistrationDraft?

    fun listOwned(tenantId: UUID, createdBy: UUID): Flow<RegistrationDraft>

    suspend fun deleteOwned(id: UUID, tenantId: UUID, createdBy: UUID): Boolean

    /** Platform-scoped: used by the nightly purge only. Returns rows removed. */
    suspend fun purgeExpired(): Long
}

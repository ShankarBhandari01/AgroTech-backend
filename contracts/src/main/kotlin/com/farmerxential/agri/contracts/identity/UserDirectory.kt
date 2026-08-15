package com.farmerxential.agri.contracts.identity

import java.util.UUID

/**
 * Batched id -> person lookup.
 *
 * Batched rather than single-id on purpose: every current caller is resolving the actors of a whole
 * page of rows, and a per-row lookup is the N+1 this replaced.
 */
interface UserDirectory {
    suspend fun findAllById(ids: Collection<UUID>): List<UserBrief>

    /** One person, for the callers that genuinely have a single id — notifications, mostly. */
    suspend fun findById(id: UUID): UserBrief?
}

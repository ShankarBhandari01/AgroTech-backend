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

    /**
     * Everyone in [tenantId] holding at least one of [roles], for fanning a notification out to an
     * audience. An EMPTY collection means every user in the tenant — matching the convention
     * NotificationPayload.audienceRoles already uses, where null or empty is "everyone".
     */
    suspend fun findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief>
}

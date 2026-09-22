package com.farmerxential.agri.contracts.identity

import java.util.UUID

/** Batched id -> person lookup; a per-row variant would be the N+1 this replaced. */
interface UserDirectory {
    suspend fun findAllById(ids: Collection<UUID>): List<UserBrief>

    /** One person, for the callers that genuinely have a single id — notifications, mostly. */
    suspend fun findById(id: UUID): UserBrief?

    /** Everyone in [tenantId] holding any of [roles]; EMPTY means everyone, as audienceRoles does. */
    suspend fun findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief>

    /** How many people belong to [tenantId]. A count, not a list — the callers only render a number. */
    suspend fun countInTenant(tenantId: UUID): Long
}

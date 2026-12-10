package com.farmerxential.agri.contracts.roles

import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * What features other than `roles` may do with roles: read a person's role names, resolve a role
 * by name within a tenant, grant one, and seed the set for a new tenant.
 *
 * Deliberately not RoleRepositoryPort: no findAll, no save, no delete. Callers name roles, they do
 * not administer them.
 */
interface RoleDirectory {
    fun findRoleNamesByUserId(userId: UUID): Flow<String>

    /** Batched, to avoid the N+1 a per-user lookup would be over a page of rows. */
    fun findRoleNamesByUserIds(userIds: Collection<UUID>): Flow<Pair<UUID, String>>

    /** The role's id, or null when the tenant has no role by that name. */
    suspend fun findRoleIdByName(tenantId: UUID, name: String): UUID?

    suspend fun assignUserRole(userId: UUID, roleId: UUID)

    /**
      * Copy [templateTenantId]'s role set to [tenantId]; without it nobody there can hold a role.
      *
      * The template is a parameter rather than something this looks up. `roles` would otherwise have
      * to read the `tenants` table to find the PLATFORM row, and the caller already knows which
      * tenant is the template.
      */
    suspend fun seedRolesForTenant(tenantId: UUID, templateTenantId: UUID): Int
}

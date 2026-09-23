package com.farmerxential.agri.modules.roles.domain.port

import com.farmerxential.agri.modules.roles.domain.model.Role
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface RoleRepositoryPort {
    fun findAll(): Flow<Role>
    suspend fun findById(id: UUID): Role?
    suspend fun findByTenantIdAndName(tenantId: UUID, name: String): Role?

    /**
     * Give a newly created tenant the platform's role set (minus SUPER_ADMIN, which is
     * platform-level) with the same permissions. Without this a new organisation has no roles at
     * all and nobody in it can be assigned one.
     */
    suspend fun seedRolesForTenant(tenantId: UUID, templateTenantId: UUID): Int
    fun findRoleNamesByUserId(userId: UUID): Flow<String>
    /** Batch role-name lookup for many users at once (userId -> roleName pairs). Avoids N+1. */
    fun findRoleNamesByUserIds(userIds: Collection<UUID>): Flow<Pair<UUID, String>>
    suspend fun save(role: Role): Role
    suspend fun deleteAllByTenantId(tenantId: UUID)
    suspend fun assignUserRole(userId: UUID, roleId: UUID)
}

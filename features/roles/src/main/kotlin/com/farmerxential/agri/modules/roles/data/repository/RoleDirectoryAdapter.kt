package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.contracts.roles.RoleDirectory
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RoleDirectoryAdapter(private val roles: RoleRepositoryPort) : RoleDirectory {
    override fun findRoleNamesByUserId(userId: UUID): Flow<String> = roles.findRoleNamesByUserId(userId)
    override fun findRoleNamesByUserIds(userIds: Collection<UUID>): Flow<Pair<UUID, String>> =
        roles.findRoleNamesByUserIds(userIds)
    override suspend fun findRoleIdByName(tenantId: UUID, name: String): UUID? =
        roles.findByTenantIdAndName(tenantId, name)?.id
    override suspend fun assignUserRole(userId: UUID, roleId: UUID) = roles.assignUserRole(userId, roleId)
    override suspend fun seedRolesForTenant(tenantId: UUID, templateTenantId: UUID): Int =
        roles.seedRolesForTenant(tenantId, templateTenantId)
}

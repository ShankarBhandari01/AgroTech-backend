package com.farmerxential.agri.modules.roles.domain.usecase

import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.dto.response.AdminRoleResponse
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface RolesService {
    fun getAllRoles(): Flow<Role>
    suspend fun getAllRolesWithPermissions(): List<AdminRoleResponse>
    suspend fun createRole(tenantIdStr: String, name: String, description: String? = null): Role
    suspend fun getRoleById(id: UUID): Role
    suspend fun getAllPermissions(): List<Permission>
    suspend fun createPermission(name: String, description: String? = null): Permission
    fun getPermissionsForRole(roleId: UUID): Flow<Permission>
    suspend fun assignPermissionsToRole(roleId: UUID, permissionIds: List<UUID>)
    suspend fun revokePermissionFromRole(roleId: UUID, permissionId: UUID)
    suspend fun getModules(): List<PlatformModule>
    suspend fun createModule(name: String, description: String? = null): PlatformModule
}

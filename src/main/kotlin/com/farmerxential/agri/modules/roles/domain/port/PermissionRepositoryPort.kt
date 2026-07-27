package com.farmerxential.agri.modules.roles.domain.port

import com.farmerxential.agri.modules.roles.domain.model.Permission
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface PermissionRepositoryPort {
    fun findAll(): Flow<Permission>
    suspend fun findById(id: UUID): Permission?
    suspend fun findByName(name: String): Permission?
    suspend fun save(permission: Permission): Permission
    suspend fun saveAll(permissions: List<Permission>): List<Permission>
    fun findPermissionsByRoleId(roleId: UUID): Flow<Permission>
    suspend fun assignPermissionToRole(roleId: UUID, permissionId: UUID)
    suspend fun removePermissionFromRole(roleId: UUID, permissionId: UUID)
}

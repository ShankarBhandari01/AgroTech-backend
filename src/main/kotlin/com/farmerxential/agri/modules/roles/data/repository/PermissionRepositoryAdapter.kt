package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.PermissionEntity
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.port.PermissionRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class PermissionRepositoryAdapter(
    private val repository: PermissionR2dbcRepository,
    private val rolePermissionRepository: RolePermissionR2dbcRepository
) : PermissionRepositoryPort {

    override fun findAll(): Flow<Permission> = repository.findAll().map { it.toDomain() }

    override suspend fun findById(id: UUID): Permission? = repository.findById(id)?.toDomain()

    override suspend fun findByName(name: String): Permission? = repository.findByName(name)?.toDomain()

    override suspend fun save(permission: Permission): Permission = repository.save(permission.toEntity()).toDomain()

    override suspend fun saveAll(permissions: List<Permission>): List<Permission> =
        repository.saveAll(permissions.map { it.toEntity() }).toList().map { it.toDomain() }

    override fun findPermissionsByRoleId(roleId: UUID): Flow<Permission> =
        repository.findPermissionsByRoleId(roleId).map { it.toDomain() }

    override fun findRolePermissionsByRoleIds(roleIds: Collection<UUID>): Flow<Triple<UUID, UUID, String>> =
        rolePermissionRepository.findRolePermissionsByRoleIds(roleIds).map { Triple(it.roleId, it.permissionId, it.permissionName) }

    override suspend fun assignPermissionToRole(roleId: UUID, permissionId: UUID) {
        // Idempotent (ON CONFLICT DO NOTHING) — re-assigning an existing permission is a no-op,
        // not a duplicate-key 500.
        rolePermissionRepository.insertIfAbsent(roleId, permissionId)
    }

    override suspend fun removePermissionFromRole(roleId: UUID, permissionId: UUID) =
        rolePermissionRepository.deleteByRoleIdAndPermissionId(roleId, permissionId)

    private fun PermissionEntity.toDomain() = Permission(id = id, name = name, description = description, createdAt = createdAt)

    private fun Permission.toEntity() = PermissionEntity(id = id, name = name, description = description, createdAt = createdAt)
}

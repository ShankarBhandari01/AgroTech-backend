package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.RoleEntity
import com.farmerxential.agri.modules.roles.data.entity.UserRoleEntity
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RoleRepositoryAdapter(
    private val repository: RoleR2dbcRepository,
    private val userRoleRepository: UserRoleR2dbcRepository
) : RoleRepositoryPort {

    override fun findAll(): Flow<Role> = repository.findAll().map { it.toDomain() }

    override suspend fun findById(id: UUID): Role? = repository.findById(id)?.toDomain()

    override suspend fun findByName(name: String): Role? = repository.findByName(name)?.toDomain()

    override fun findRoleNamesByUserId(userId: UUID): Flow<String> = repository.findRoleNamesByUserId(userId)

    override fun findRoleNamesByUserIds(userIds: Collection<UUID>): Flow<Pair<UUID, String>> =
        repository.findRoleNamesByUserIds(userIds).map { it.userId to it.name }

    override suspend fun save(role: Role): Role = repository.save(role.toEntity()).toDomain()

    override suspend fun deleteAllByTenantId(tenantId: UUID) = repository.deleteAllByTenantId(tenantId)

    override suspend fun assignUserRole(userId: UUID, roleId: UUID) {
        userRoleRepository.save(UserRoleEntity(userId = userId, roleId = roleId))
    }

    private fun RoleEntity.toDomain() = Role(id = id, tenantId = tenantId, name = name, description = description, createdAt = createdAt)

    private fun Role.toEntity() = RoleEntity(id = id, tenantId = tenantId, name = name, description = description, createdAt = createdAt)
}

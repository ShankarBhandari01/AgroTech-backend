package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.core.security.TenantContext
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

    override suspend fun findByTenantIdAndName(tenantId: UUID, name: String): Role? =
        repository.findByTenantIdAndName(tenantId, name)?.toDomain()

    /**
     * Platform scope, and it is load-bearing rather than convenient.
     *
     * Both statements are INSERT ... SELECT that read the PLATFORM tenant's roles as the template.
     * Tenant creation runs under the NEW tenant's context, and V36 put `roles` under row-level
     * security — so the template rows are invisible to the SELECT, nothing is copied, and
     * TenantServiceImpl.seedRoles throws "no roles were seeded". Signup failed for every
     * new organisation from V36 onward; it went unnoticed because no tenant was created after that
     * migration landed.
     *
     * The span is the whole call because the read and the write are one statement and cannot be
     * separated. This is the same inherently cross-tenant lookup V36's own comment describes for
     * invite tokens: the row being found belongs to a tenant other than the caller's.
     */
    override suspend fun seedRolesForTenant(tenantId: UUID, templateTenantId: UUID): Int =
        TenantContext.withPlatformScope {
            val roles = repository.seedRolesFromPlatformTemplate(tenantId, templateTenantId)
            // Permissions second and unconditionally: a partially seeded tenant (roles created,
            // grants missing) would look correct in the UI and deny everything at runtime.
            repository.seedRolePermissionsFromPlatformTemplate(tenantId, templateTenantId)
            roles.toInt()
        }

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

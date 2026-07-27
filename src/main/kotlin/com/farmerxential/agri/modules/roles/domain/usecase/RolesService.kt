package com.farmerxential.agri.modules.roles.domain.usecase

import com.farmerxential.agri.core.enums.TenantType
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.port.ModuleRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.PermissionRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.shared.constants.PermissionConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID

interface RolesService {
    fun getAllRoles(): Flow<Role>
    suspend fun createRole(name: String, description: String? = null): Role
    suspend fun getRoleById(id: UUID): Role
    fun getAllPermissions(): Flow<Permission>
    suspend fun createPermission(name: String, description: String? = null): Permission
    suspend fun revokePermissionFromRole(roleId: UUID, permissionId: UUID)
    fun getModules(): Flow<PlatformModule>
    suspend fun createModule(name: String, description: String?, tenantIdHeader: String): PlatformModule
}

@Service
class RolesServiceImpl(
    private val roleRepository: RoleRepositoryPort,
    private val tenantRepository: TenantRepositoryPort,
    private val permissionRepository: PermissionRepositoryPort,
    private val moduleRepository: ModuleRepositoryPort,
    private val tenantResolver: TenantResolver
) : RolesService {
    override fun getAllRoles(): Flow<Role> {
        return roleRepository.findAll()
    }

    // Roles carry a tenant_id column, but in practice every role is created under the single
    // platform-owner tenant (name is globally unique) rather than scoped per-tenant, so this
    // resolves that tenant automatically instead of requiring callers to supply one.
    override suspend fun createRole(name: String, description: String?): Role {
        val existing = roleRepository.findByName(name)
        if (existing != null) {
            throw IllegalArgumentException("Role $name already exists")
        }
        val platformTenantId = tenantRepository.findFirstByType(TenantType.PLATFORM.name)?.id
            ?: throw IllegalStateException("No platform-owner tenant is configured")
        return roleRepository.save(Role(tenantId = platformTenantId, name = name, description = description))
    }

    override suspend fun getRoleById(id: UUID): Role {
        return roleRepository.findById(id)
            ?: throw IllegalArgumentException("Role not found with ID $id")
    }

    // Mirrors Nest's RoleRepository.getAllPermissions: before returning the list, auto-seeds any
    // permission that should exist but doesn't yet — the base RESOURCES x ACTIONS matrix plus one
    // resource per dynamically-created module (module.name.lowercase()) — so creating a new
    // module immediately makes its user:action/manage-style permissions assignable without a
    // separate manual step.
    override fun getAllPermissions(): Flow<Permission> = flow {
        val dynamicResources = moduleRepository.findAll().toList().map { it.name.lowercase() }
        val allResources = (PermissionConstants.RESOURCES + dynamicResources).distinct()

        val existingNames = permissionRepository.findAll().toList().map { it.name }.toSet()

        val missing = allResources.flatMap { resource ->
            PermissionConstants.ACTIONS.map { action -> "$resource:$action" }
        }.distinct().filter { it !in existingNames }
            .map { name ->
                val (resource, action) = name.split(":", limit = 2)
                Permission(name = name, description = PermissionConstants.describe(resource, action))
            }

        if (missing.isNotEmpty()) {
            permissionRepository.saveAll(missing)
        }

        emitAll(permissionRepository.findAll())
    }

    override suspend fun createPermission(name: String, description: String?): Permission {
        val existing = permissionRepository.findByName(name)
        if (existing != null) {
            throw IllegalArgumentException("Permission $name already exists")
        }
        return permissionRepository.save(Permission(name = name, description = description))
    }

    override suspend fun revokePermissionFromRole(roleId: UUID, permissionId: UUID) {
        permissionRepository.removePermissionFromRole(roleId, permissionId)
    }

    override fun getModules(): Flow<PlatformModule> {
        return moduleRepository.findAll()
    }

    override suspend fun createModule(name: String, description: String?, tenantIdHeader: String): PlatformModule {
        val tenantUuid = tenantResolver.resolve(tenantIdHeader)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdHeader")
        return moduleRepository.save(PlatformModule(name = name, description = description, tenantId = tenantUuid))
    }
}

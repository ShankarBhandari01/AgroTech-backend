package com.farmerxential.agri.modules.roles.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.port.ModuleRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.PermissionRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.roles.dto.response.AdminRoleResponse
import com.farmerxential.agri.modules.roles.dto.response.RolePermissionBrief
import com.farmerxential.agri.shared.constants.PermissionConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

interface RolesService {
    fun getAllRoles(): Flow<Role>
    suspend fun getAllRolesWithPermissions(): List<AdminRoleResponse>
    suspend fun createRole(tenantIdStr: String, name: String, description: String? = null): Role
    suspend fun getRoleById(id: UUID): Role
    fun getAllPermissions(): Flow<Permission>
    suspend fun createPermission(name: String, description: String? = null): Permission
    fun getPermissionsForRole(roleId: UUID): Flow<Permission>
    suspend fun assignPermissionsToRole(roleId: UUID, permissionIds: List<UUID>)
    suspend fun revokePermissionFromRole(roleId: UUID, permissionId: UUID)
    fun getModules(): Flow<PlatformModule>
    suspend fun createModule(name: String, description: String? = null): PlatformModule
}

@Service
class RolesServiceImpl(
    private val roleRepository: RoleRepositoryPort,
    private val permissionRepository: PermissionRepositoryPort,
    private val moduleRepository: ModuleRepositoryPort,
    private val tenantResolver: TenantResolver
) : RolesService {
    override fun getAllRoles(): Flow<Role> {
        return roleRepository.findAll()
    }

    override suspend fun getAllRolesWithPermissions(): List<AdminRoleResponse> {
        val roles = roleRepository.findAll().toList()
        val roleIds = roles.mapNotNull { it.id }
        val permsByRole: Map<UUID, List<RolePermissionBrief>> = if (roleIds.isNotEmpty()) {
            permissionRepository.findRolePermissionsByRoleIds(roleIds).toList()
                .groupBy({ it.first }, { RolePermissionBrief(it.second, it.third) })
        } else {
            emptyMap()
        }
        return roles.map { role -> AdminRoleResponse.from(role, permsByRole[role.id] ?: emptyList()) }
    }

    override suspend fun createRole(tenantIdStr: String, name: String, description: String?): Role {
        // Role names are unique PER TENANT (V28), so the duplicate check has to be too — otherwise
        // one tenant already having "FIELD_LEAD" blocks every other tenant from creating it.
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: throw IllegalArgumentException("Unknown tenant")
        val existing = roleRepository.findByTenantIdAndName(tenantUuid, name)
        if (existing != null) {
            throw IllegalArgumentException("Role $name already exists")
        }
        // Saved to the CALLER's tenant, not the platform's. Every custom role used to land on the
        // platform tenant, which is why one tenant ended up owning all of them — and, under the old
        // global unique-on-name index, why no other tenant could create a role at all.
        return roleRepository.save(Role(tenantId = tenantUuid, name = name, description = description))
    }

    override suspend fun getRoleById(id: UUID): Role {
        return roleRepository.findById(id)
            ?: throw IllegalArgumentException("Role not found with ID $id")
    }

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

    override fun getPermissionsForRole(roleId: UUID): Flow<Permission> =
        permissionRepository.findPermissionsByRoleId(roleId)

    /**
     * Transactional because a partial grant is worse than none: the caller sends the permission set
     * a role should have, and half of it applied leaves an authorization state nobody asked for.
     * Every id is validated before any is written, so a bad id in the list fails the whole call.
     */
    @Transactional
    override suspend fun assignPermissionsToRole(roleId: UUID, permissionIds: List<UUID>) {
        roleRepository.findById(roleId)
            ?: throw IllegalArgumentException("Role not found with ID $roleId")

        permissionIds.forEach { permissionId ->
            permissionRepository.findById(permissionId)
                ?: throw IllegalArgumentException("Permission not found with ID $permissionId")
        }

        permissionIds.forEach { permissionId ->
            permissionRepository.assignPermissionToRole(roleId, permissionId)
        }
    }

    override suspend fun revokePermissionFromRole(roleId: UUID, permissionId: UUID) {
        permissionRepository.removePermissionFromRole(roleId, permissionId)
    }

    override fun getModules(): Flow<PlatformModule> = flow {
        val existing = moduleRepository.findAll().toList()
        val existingNames = existing.map { it.name.lowercase() }.toSet()

        val defaultModules = listOf(
            PlatformModule(name = "sentinelearth", description = "Interactive 3D Sentinel Earth Satellite Imagery & GIS"),
            PlatformModule(name = "dashboard", description = "Platform Overview & Early Warning Dashboard"),
            PlatformModule(name = "crop-health", description = "Crop Health Monitoring & Satellite Spectral Vigor"),
            PlatformModule(name = "weather", description = "168h Telemetry & Weather Forecasts"),
            PlatformModule(name = "alerts", description = "Active Early Warning Risk Alerts"),
            PlatformModule(name = "reports", description = "Analytics & Intervention Reports"),
            PlatformModule(name = "users", description = "User Management & RBAC Permissions"),
            PlatformModule(name = "farmers", description = "Farmer Directory & Vulnerability Scores"),
            PlatformModule(name = "tenants", description = "Tenant & Multi-Organization Management"),
            PlatformModule(name = "settings", description = "System Settings & Configuration"),
            PlatformModule(name = "roles", description = "Role & Permission Management"),
            PlatformModule(name = "interventions", description = "Field Extension Interventions")
        )

        val missing = defaultModules.filter { it.name.lowercase() !in existingNames }
        for (m in missing) {
            try {
                moduleRepository.save(m)
            } catch (_: Exception) { }
        }

        val allModules = moduleRepository.findAll().toList()
        emitAll(allModules.asFlow())
    }

    override suspend fun createModule(name: String, description: String?): PlatformModule {
        return moduleRepository.save(PlatformModule(name = name, description = description))
    }
}

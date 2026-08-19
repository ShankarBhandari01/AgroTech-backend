package com.farmerxential.agri.modules.roles.domain.usecase

import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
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
import com.farmerxential.agri.core.observability.auditDiff

@Service
class RolesServiceImpl(
    private val roleRepository: RoleRepositoryPort,
    private val permissionRepository: PermissionRepositoryPort,
    private val moduleRepository: ModuleRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val tenantCache: TenantScopedCache,
    private val globalCache: CacheService,
    private val cacheProperties: CacheProperties,
    private val auditRecorder: com.farmerxential.agri.core.observability.AuditRecorder
) : RolesService {
    override fun getAllRoles(): Flow<Role> {
        return roleRepository.findAll()
    }

    /**
     * Tenant-scoped, unlike the permission and module lists below, and the difference is not
     * cosmetic: `roleRepository.findAll()` returns every role the CONNECTION can see, and what it
     * can see is decided by the row-level-security policy stamped from app.tenant_id. The filtering
     * happens inside the query; a cache sits outside it. Stored globally, this list would hand one
     * organisation's roles to the next caller.
     */
    override suspend fun getAllRolesWithPermissions(): List<AdminRoleResponse> =
        tenantCache.getOrLoad(ROLES_CACHE, CACHE_KEY, cacheProperties.referenceData) {
            buildRolesWithPermissions()
        }

    private suspend fun buildRolesWithPermissions(): List<AdminRoleResponse> {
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
            .also { saved ->
                tenantCache.evict(ROLES_CACHE, CACHE_KEY)
                audit("role", saved.name, "CREATE", saved.id?.toString(), null)
            }
    }

    override suspend fun getRoleById(id: UUID): Role {
        return roleRepository.findById(id)
            ?: throw IllegalArgumentException("Role not found with ID $id")
    }

    /**
     * Cached globally: permissions carry no tenant column and the catalogue is identical for
     * everyone.
     *
     * Note this is a read that WRITES — it backfills any `resource:action` row that does not exist
     * yet, including for modules added at runtime. Caching it means that backfill no longer runs on
     * every single call, which is the point; the cost is that a new module's permissions would not
     * appear until the entry expired, so [createModule] evicts this list as well as its own.
     */
    override suspend fun getAllPermissions(): List<Permission> =
        globalCache.getOrLoad(PERMISSIONS_CACHE, CACHE_KEY, cacheProperties.referenceData) {
            seedAndListPermissions()
        }

    private suspend fun seedAndListPermissions(): List<Permission> {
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

        return permissionRepository.findAll().toList()
    }

    override suspend fun createPermission(name: String, description: String?): Permission {
        val existing = permissionRepository.findByName(name)
        if (existing != null) {
            throw IllegalArgumentException("Permission $name already exists")
        }
        return permissionRepository.save(Permission(name = name, description = description))
            .also { saved ->
                globalCache.evict(PERMISSIONS_CACHE, CACHE_KEY)
                audit("permission", saved.name, "CREATE", saved.id?.toString(), null)
            }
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
        tenantCache.evict(ROLES_CACHE, CACHE_KEY)

        // Who can do what is the single most consequential thing an admin changes, and it left no
        // trace at all before this. The granted names are recorded, not their ids: "role FIELD_LEAD
        // gained farmers:approve" is readable a year later; a list of UUIDs is not.
        val role = roleRepository.findById(roleId)
        val granted = permissionIds.mapNotNull { permissionRepository.findById(it)?.name }
        audit(
            entityType = "role",
            label = role?.name ?: "Role $roleId",
            actionType = "GRANT",
            resourceId = roleId.toString(),
            changes = auditDiff(
                emptyList<String>(), granted,
                mapOf("permissions" to { p: List<String> -> p.joinToString(", ").ifBlank { null } }),
            ),
        )
    }

    override suspend fun revokePermissionFromRole(roleId: UUID, permissionId: UUID) {
        val role = roleRepository.findById(roleId)
        val permission = permissionRepository.findById(permissionId)
        permissionRepository.removePermissionFromRole(roleId, permissionId)
        tenantCache.evict(ROLES_CACHE, CACHE_KEY)

        audit(
            entityType = "role",
            label = role?.name ?: "Role $roleId",
            actionType = "REVOKE",
            resourceId = roleId.toString(),
            changes = auditDiff(
                listOf(permission?.name ?: permissionId.toString()), emptyList<String>(),
                mapOf("permissions" to { p: List<String> -> p.joinToString(", ").ifBlank { null } }),
            ),
        )
    }

    /** Best-effort: a permission change must not fail because the record of it could not be written. */
    private suspend fun audit(
        entityType: String,
        label: String,
        actionType: String,
        resourceId: String?,
        changes: String?,
    ) {
        runCatching {
            auditRecorder.recordChange(entityType, label, actionType, resourceId, changes)
        }
    }

    /** Global, and seeds the default set on first read the same way permissions do. */
    override suspend fun getModules(): List<PlatformModule> =
        globalCache.getOrLoad(MODULES_CACHE, CACHE_KEY, cacheProperties.referenceData) {
            seedAndListModules()
        }

    private suspend fun seedAndListModules(): List<PlatformModule> {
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

        return moduleRepository.findAll().toList()
    }

    /**
     * Evicts the PERMISSION list as well as the module list. A module name is what generates
     * `<module>:read`, `<module>:write` and the rest in [getAllPermissions], so a new module whose
     * permissions are still cached would be invisible to the role editor until the TTL expired.
     */
    override suspend fun createModule(name: String, description: String?): PlatformModule =
        moduleRepository.save(PlatformModule(name = name, description = description)).also {
            globalCache.evict(MODULES_CACHE, CACHE_KEY)
            globalCache.evict(PERMISSIONS_CACHE, CACHE_KEY)
        }

    private companion object {
        const val ROLES_CACHE = "roles"
        const val PERMISSIONS_CACHE = "permissions"
        const val MODULES_CACHE = "platform_modules"
        const val CACHE_KEY = "all"
    }
}

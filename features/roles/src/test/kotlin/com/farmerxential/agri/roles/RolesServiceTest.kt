package com.farmerxential.agri.roles

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.testsupport.PassthroughCacheService
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.port.ModuleRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.PermissionRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.roles.domain.usecase.RolesService
import com.farmerxential.agri.modules.roles.domain.usecase.RolesServiceImpl
import com.farmerxential.agri.shared.constants.PermissionConstants
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class RolesServiceTest {

    /** Tenant identifier as the controller passes it (slug or uuid string). */
    private val TENANT_ID = "farmerxential"


    private lateinit var roleRepository: RoleRepositoryPort
    private lateinit var permissionRepository: PermissionRepositoryPort
    private lateinit var moduleRepository: ModuleRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var rolesService: RolesService

    @BeforeEach
    fun setUp() {
        roleRepository = mockk()
        permissionRepository = mockk()
        moduleRepository = mockk()
        tenantResolver = mockk()
        rolesService = RolesServiceImpl(
            roleRepository, permissionRepository, moduleRepository, tenantResolver,
            TenantScopedCache(PassthroughCacheService()), PassthroughCacheService(), CacheProperties(),
            mockk<com.farmerxential.agri.core.observability.AuditRecorder>(relaxed = true),
        )
    }

    @Test
    fun `createRole creates new role when role name is unique`() = runTest {
        // Arrange
        val name = "AGRICULTURAL_OFFICER"
        val platformTenantId = UUID.randomUUID()
        val platformTenant = Tenant(id = platformTenantId, name = "farmerxential", slug = "farmerxential-org", code = "FARM")
        val mockRole = Role(
            id = UUID.randomUUID(),
            tenantId = platformTenantId,
            name = name,
            description = "Field Officer"
        )

        coEvery { tenantResolver.resolve(TENANT_ID) } returns platformTenantId
        coEvery { roleRepository.findByTenantIdAndName(any(), name) } returns null
        coEvery { roleRepository.save(any()) } returns mockRole

        // Act
        val result = rolesService.createRole(TENANT_ID, name, "Field Officer")

        // Assert
        assertNotNull(result)
        assertEquals(name, result.name)

        coVerify(exactly = 1) { roleRepository.save(any()) }
    }

    // Replaces "throws when no platform tenant is configured". That behaviour is gone: a custom
    // role now belongs to the tenant that created it, so there is no platform lookup left to fail.
    // What matters instead is that it is saved against the CALLER's tenant.
    @Test
    fun `createRole saves the role against the caller's own tenant`() = runTest {
        val name = "AGRICULTURAL_OFFICER"
        val tenantUuid = UUID.randomUUID()
        coEvery { tenantResolver.resolve(TENANT_ID) } returns tenantUuid
        coEvery { roleRepository.findByTenantIdAndName(tenantUuid, name) } returns null
        val saved = slot<Role>()
        coEvery { roleRepository.save(capture(saved)) } answers { saved.captured }

        rolesService.createRole(TENANT_ID, name)

        assertEquals(tenantUuid, saved.captured.tenantId)
    }

    @Test
    fun `getAllPermissions auto-seeds missing base and module-derived permissions`() = runTest {
        // Arrange
        val existingPermission = Permission(id = UUID.randomUUID(), name = "user:read", description = "Can read users")
        val weatherModule = PlatformModule(id = UUID.randomUUID(), name = "Weather")

        every { moduleRepository.findAll() } returns flowOf(weatherModule)
        every { permissionRepository.findAll() } returns flowOf(existingPermission)
        val savedSlot = slot<List<Permission>>()
        coEvery { permissionRepository.saveAll(capture(savedSlot)) } returns emptyList()

        // Act
        rolesService.getAllPermissions().toList()

        // Assert: base RESOURCES x ACTIONS plus one dynamic "weather" resource x ACTIONS,
        // minus the one permission ("user:read") that already exists.
        val expectedMissingCount =
            (PermissionConstants.RESOURCES.size + 1) * PermissionConstants.ACTIONS.size - 1
        val saved = savedSlot.captured

        assertEquals(expectedMissingCount, saved.size)
        assertTrue(saved.none { it.name == "user:read" })
        assertTrue(saved.any { it.name == "weather:manage" })
    }

    @Test
    fun `getAllRolesWithPermissions groups each role's assigned permissions`() = runTest {
        val adminId = UUID.randomUUID()
        val viewerId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()
        val permA = UUID.randomUUID()
        val permB = UUID.randomUUID()

        every { roleRepository.findAll() } returns flowOf(
            Role(id = adminId, tenantId = tenantId, name = "ADMIN", description = null),
            Role(id = viewerId, tenantId = tenantId, name = "VIEWER", description = null)
        )
        // One batched query returns (roleId, permissionId, permissionName) triples for all roles.
        every { permissionRepository.findRolePermissionsByRoleIds(any()) } returns flowOf(
            Triple(adminId, permA, "users:manage"),
            Triple(adminId, permB, "users:read"),
            Triple(viewerId, permB, "users:read")
        )

        val result = rolesService.getAllRolesWithPermissions()

        val admin = result.first { it.name == "ADMIN" }
        val viewer = result.first { it.name == "VIEWER" }
        assertEquals(2, admin.rolePermissions.size)
        assertEquals(setOf(permA, permB), admin.rolePermissions.map { it.permissionId }.toSet())
        assertEquals(1, viewer.rolePermissions.size)
        assertEquals(permB, viewer.rolePermissions.first().permissionId)
    }

    @Test
    fun `getAllRolesWithPermissions returns empty permission list for a role with none`() = runTest {
        val roleId = UUID.randomUUID()
        every { roleRepository.findAll() } returns flowOf(
            Role(id = roleId, tenantId = UUID.randomUUID(), name = "GUEST", description = null)
        )
        every { permissionRepository.findRolePermissionsByRoleIds(any()) } returns flowOf()

        val result = rolesService.getAllRolesWithPermissions()

        assertEquals(1, result.size)
        assertTrue(result.first().rolePermissions.isEmpty())
    }
}

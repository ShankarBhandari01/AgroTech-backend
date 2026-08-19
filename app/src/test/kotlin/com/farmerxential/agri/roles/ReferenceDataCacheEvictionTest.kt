package com.farmerxential.agri.roles

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.port.ModuleRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.PermissionRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.roles.domain.usecase.RolesServiceImpl
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.testsupport.PassthroughCacheService
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The reference lists (roles, permissions, modules) are cached for half an hour, so their
 * correctness rests entirely on the write path evicting them. An eviction that is quietly dropped
 * does not fail anything — it just serves a stale list until the TTL runs out, which is the kind of
 * bug that gets reported as "I added it and it isn't there" days later.
 */
class ReferenceDataCacheEvictionTest {

    private val globalCache = PassthroughCacheService()
    private val roleRepository = mockk<RoleRepositoryPort>()
    private val permissionRepository = mockk<PermissionRepositoryPort>()
    private val moduleRepository = mockk<ModuleRepositoryPort>()

    private val service = RolesServiceImpl(
        roleRepository,
        permissionRepository,
        moduleRepository,
        mockk<TenantResolver>(),
        TenantScopedCache(PassthroughCacheService()),
        globalCache,
        CacheProperties(),
        mockk<com.farmerxential.agri.core.observability.AuditRecorder>(relaxed = true),
    )

    /**
     * The coupling worth protecting. A module name is what generates `<module>:read`,
     * `<module>:write` and the rest inside getAllPermissions, so adding a module changes the
     * PERMISSION list too. Evicting only the module list would leave the new module's permissions
     * invisible in the role editor for up to the full TTL — and nothing about the module list
     * looking correct would hint at why.
     */
    @Test
    fun `creating a module evicts the permission list as well as the module list`() = runTest {
        val module = PlatformModule(name = "irrigation", description = "Irrigation scheduling")
        coEvery { moduleRepository.save(any()) } returns module

        service.createModule("irrigation", "Irrigation scheduling")

        assertThat(globalCache.evicted.map { it.first })
            .describedAs("caches evicted after createModule")
            .contains("platform_modules", "permissions")
    }

    @Test
    fun `creating a permission evicts the permission list`() = runTest {
        val permission = Permission(name = "irrigation:read", description = "Read irrigation")
        coEvery { permissionRepository.findByName("irrigation:read") } returns null
        coEvery { permissionRepository.save(any()) } returns permission

        service.createPermission("irrigation:read", "Read irrigation")

        assertThat(globalCache.evicted.map { it.first }).contains("permissions")
    }

    /** A rejected write must leave the cache alone — there is nothing new to show. */
    @Test
    fun `a duplicate permission is refused and evicts nothing`() = runTest {
        val existing = Permission(name = "irrigation:read", description = "Read irrigation")
        coEvery { permissionRepository.findByName("irrigation:read") } returns existing

        runCatching { service.createPermission("irrigation:read", "Read irrigation") }

        assertThat(globalCache.evicted).isEmpty()
    }
}

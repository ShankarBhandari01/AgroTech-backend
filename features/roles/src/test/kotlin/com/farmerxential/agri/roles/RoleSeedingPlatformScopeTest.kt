package com.farmerxential.agri.roles

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.roles.data.repository.RoleR2dbcRepository
import com.farmerxential.agri.modules.roles.data.repository.RoleRepositoryAdapter
import com.farmerxential.agri.modules.roles.data.repository.UserRoleR2dbcRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Seeding a new tenant's roles copies them from the PLATFORM tenant. V36 put `roles` under
 * row-level security, and tenant creation runs under the NEW tenant's context — so without an
 * explicit platform scope the template rows are invisible to the INSERT ... SELECT, nothing is
 * copied, and TenantServiceImpl.seedRoles throws "no roles were seeded".
 *
 * That is not hypothetical: it was reproduced against Postgres with V36's policy. Under the new
 * tenant's scope the statement seeded 0 roles; under platform scope it seeded 3. Signup was broken
 * for every new organisation from V36 onward, and went unnoticed because no tenant had been created
 * since that migration landed.
 *
 * These tests assert the condition the DATABASE depends on — that platform scope is active at the
 * moment each seeding query runs — rather than that a particular wrapper function was called.
 */
class RoleSeedingPlatformScopeTest {

    private val repository: RoleR2dbcRepository = mockk()
    private val userRoleRepository: UserRoleR2dbcRepository = mockk()
    private val adapter = RoleRepositoryAdapter(repository, userRoleRepository)

    private val tenantId = UUID.randomUUID()
    private val templateTenantId = UUID.randomUUID()

    /** Reads the flag the RLS policy's `app_platform_scope()` arm is fed from. */
    private suspend fun platformScopeActive(): Boolean {
        val ctx = coroutineContext[ReactorContext]?.context ?: return false
        return ctx.hasKey(TenantContext.PLATFORM_SCOPE_KEY) &&
            ctx.get<Any>(TenantContext.PLATFORM_SCOPE_KEY) == true
    }

    @Test
    fun `the roles template query runs under platform scope`() = runTest {
        var scopeDuringQuery = false
        coEvery { repository.seedRolesFromPlatformTemplate(tenantId, templateTenantId) } coAnswers {
            scopeDuringQuery = platformScopeActive()
            3L
        }
        coEvery { repository.seedRolePermissionsFromPlatformTemplate(tenantId, templateTenantId) } returns 12L

        adapter.seedRolesForTenant(tenantId, templateTenantId)

        assertTrue(scopeDuringQuery, "roles are copied from another tenant; without platform scope RLS hides the template")
    }

    @Test
    fun `the permissions template query runs under platform scope too`() = runTest {
        var scopeDuringQuery = false
        coEvery { repository.seedRolesFromPlatformTemplate(tenantId, templateTenantId) } returns 3L
        coEvery { repository.seedRolePermissionsFromPlatformTemplate(tenantId, templateTenantId) } coAnswers {
            scopeDuringQuery = platformScopeActive()
            12L
        }

        adapter.seedRolesForTenant(tenantId, templateTenantId)

        // A tenant with roles but no grants looks correct in the UI and denies everything at runtime,
        // so this half matters as much as the first.
        assertTrue(scopeDuringQuery, "permission grants are copied from another tenant's roles")
    }

    @Test
    fun `the seeded role count is returned to the caller`() = runTest {
        coEvery { repository.seedRolesFromPlatformTemplate(tenantId, templateTenantId) } returns 3L
        coEvery { repository.seedRolePermissionsFromPlatformTemplate(tenantId, templateTenantId) } returns 12L

        // TenantServiceImpl throws when this is 0 — the count must survive the wrapper.
        assertEquals(3, adapter.seedRolesForTenant(tenantId, templateTenantId))
    }
}

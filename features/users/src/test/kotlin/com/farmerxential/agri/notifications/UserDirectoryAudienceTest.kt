package com.farmerxential.agri.notifications

import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.domain.usecase.UserDirectoryService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class UserDirectoryAudienceTest {

    private lateinit var users: UserRepositoryPort
    private lateinit var directory: UserDirectoryService

    private val tenantId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        users = mockk()
        directory = UserDirectoryService(users)
    }

    // User's non-defaulted parameters are tenantId, firstName, lastName, phone and passwordHash.
    private fun user(first: String) = User(
        id = UUID.randomUUID(),
        tenantId = tenantId,
        firstName = first,
        lastName = "Admin",
        email = "$first@example.test",
        phone = "+2348000000000",
        passwordHash = "irrelevant"
    )

    @Test
    fun `resolves every user holding any of the named roles`() = runTest {
        val roles = listOf("ADMIN", "OWNER")
        every { users.findAllByTenantAndRoles(tenantId, roles) } returns flowOf(user("ada"), user("obi"))

        val result = directory.findByRolesInTenant(tenantId, roles)

        assertEquals(2, result.size)
        assertEquals("ada@example.test", result[0].email)
    }

    @Test
    fun `an empty role list means every user in the tenant`() = runTest {
        every { users.findAllByTenantAndRoles(tenantId, emptyList()) } returns flowOf(user("ada"))

        val result = directory.findByRolesInTenant(tenantId, emptyList())

        assertEquals(1, result.size)
    }
}

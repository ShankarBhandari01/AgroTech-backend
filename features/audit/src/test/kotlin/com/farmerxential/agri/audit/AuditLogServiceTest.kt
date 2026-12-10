package com.farmerxential.agri.audit

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogServiceImpl
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class AuditLogServiceTest {

    private lateinit var repository: AuditLogRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var userDirectory: com.farmerxential.agri.contracts.identity.UserDirectory
    private lateinit var tenantDirectory: com.farmerxential.agri.contracts.tenant.TenantDirectory
    private lateinit var service: AuditLogService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        tenantResolver = mockk()
        userDirectory = mockk()
        tenantDirectory = mockk()
        service = AuditLogServiceImpl(repository, userDirectory, tenantResolver, tenantDirectory)
    }

    // The admin panel renders log.user.firstName; the table stores only a user_id, so before this
    // every row — attributed or not — displayed as "System / Guest".
    @Test
    fun `getAuditLogs resolves the actor for attributed rows and leaves anonymous ones null`() = runTest {
        val actorId = UUID.randomUUID()
        val attributed = UserActivityLog(id = UUID.randomUUID(), userId = actorId, action = "LOGIN", resource = "auth/login")
        val anonymous = UserActivityLog(id = UUID.randomUUID(), userId = null, action = "LOGIN", resource = "auth/login")

        coEvery { repository.findAllFiltered(any(), any(), any(), any(), any()) } returns
            kotlinx.coroutines.flow.flowOf(attributed, anonymous)
        coEvery { repository.countAllFiltered(any(), any(), any()) } returns 2
        coEvery { userDirectory.findAllById(any()) } returns listOf(
            com.farmerxential.agri.contracts.identity.UserBrief(
                id = actorId, firstName = "Ada", lastName = "Obi", email = "ada@example.com"
            )
        )

        val page = service.getAuditLogs(1, 15, null, null, null)

        assertEquals("Ada", page.data[0].user?.firstName)
        assertEquals("ada@example.com", page.data[0].user?.email)
        assertNull(page.data[1].user, "a row with no user_id has no actor to resolve")
        // One batched lookup for the page, not one per row.
        coVerify(exactly = 1) { userDirectory.findAllById(any()) }
    }

    @Test
    fun `recordLog saves and returns audit entry`() = runTest {
        // Arrange
        val tenantId = "adamawa-tenant"
        val tenantUuid = UUID.randomUUID()
        val mockLog = UserActivityLog(
            id = UUID.randomUUID(),
            tenantId = tenantUuid,
            action = "USER_LOGIN",
            resource = "AuthService"
        )

        coEvery { tenantResolver.resolve(tenantId) } returns tenantUuid
        coEvery { repository.save(any()) } returns mockLog

        // Act
        val result = service.recordLog(
            tenantId,
            CreateAuditLogRequest(action = "USER_LOGIN", resource = "AuthService", details = "User Musa logged in")
        )

        // Assert
        assertNotNull(result)
        assertEquals("USER_LOGIN", result.action)

        coVerify(exactly = 1) { repository.save(any()) }
    }

    @Test
    fun `getPlatformAuditLogs reads across tenants and names the organisation on every row`() = runTest {
        val tenantA = UUID.randomUUID()
        val tenantB = UUID.randomUUID()
        val rows = listOf(
            UserActivityLog(id = UUID.randomUUID(), userId = null, tenantId = tenantA, action = "APPROVE", resource = "tenant"),
            UserActivityLog(id = UUID.randomUUID(), userId = null, tenantId = tenantB, action = "LOGIN", resource = "auth/login"),
        )

        coEvery { repository.findAllFilteredAcrossTenants(null, null, null, 25, 0) } returns rows
        coEvery { repository.countAllFilteredAcrossTenants(null, null, null) } returns 2
        coEvery { tenantDirectory.findTenant(tenantA) } returns
            com.farmerxential.agri.contracts.tenant.TenantBrief(
                id = tenantA, code = "ADAMAW", name = "Adamawa Agriculture",
                status = com.farmerxential.agri.contracts.tenant.TenantStatus.ACTIVE,
            )
        coEvery { tenantDirectory.findTenant(tenantB) } returns
            com.farmerxential.agri.contracts.tenant.TenantBrief(
                id = tenantB, code = "ZETA01", name = null,
                status = com.farmerxential.agri.contracts.tenant.TenantStatus.ACTIVE,
            )

        val page = service.getPlatformAuditLogs(1, 25, null, null, null)

        assertEquals(2, page.data.size)
        assertEquals("Adamawa Agriculture", page.data[0].tenantName)
        // Falls back to the code rather than leaving a row in this list unattributable.
        assertEquals("ZETA01", page.data[1].tenantName)
        // And it must NOT have used the tenant-scoped queries, which would silently return only
        // the caller's own organisation.
        verify(exactly = 0) { repository.findAllFiltered(any(), any(), any(), any(), any()) }
    }
}

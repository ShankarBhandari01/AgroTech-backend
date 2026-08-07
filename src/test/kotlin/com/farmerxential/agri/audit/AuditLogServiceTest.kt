package com.farmerxential.agri.audit

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogServiceImpl
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class AuditLogServiceTest {

    private lateinit var repository: AuditLogRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var userRepository: com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
    private lateinit var service: AuditLogService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        tenantResolver = mockk()
        userRepository = mockk()
        service = AuditLogServiceImpl(repository, userRepository, tenantResolver)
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
        coEvery { userRepository.findAllById(any()) } returns kotlinx.coroutines.flow.flowOf(
            com.farmerxential.agri.modules.auth.domain.model.User(
                id = actorId, tenantId = UUID.randomUUID(), firstName = "Ada", lastName = "Obi",
                email = "ada@example.com", phone = "0800", passwordHash = "x"
            )
        )

        val page = service.getAuditLogs(1, 15, null, null, null)

        assertEquals("Ada", page.data[0].user?.firstName)
        assertEquals("ada@example.com", page.data[0].user?.email)
        assertNull(page.data[1].user, "a row with no user_id has no actor to resolve")
        // One batched lookup for the page, not one per row.
        coVerify(exactly = 1) { userRepository.findAllById(any()) }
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
}

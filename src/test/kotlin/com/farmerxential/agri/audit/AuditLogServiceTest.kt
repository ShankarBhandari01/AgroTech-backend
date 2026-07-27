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
    private lateinit var service: AuditLogService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        tenantResolver = mockk()
        service = AuditLogServiceImpl(repository, tenantResolver)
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

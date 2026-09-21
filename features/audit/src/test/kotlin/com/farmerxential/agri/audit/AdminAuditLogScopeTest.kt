package com.farmerxential.agri.audit

import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.core.security.PermissionChecker
import com.farmerxential.agri.modules.audit.controller.impl.AdminAuditLogController
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.contracts.identity.UserBrief
import com.farmerxential.agri.contracts.identity.UserDirectory
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.security.access.AccessDeniedException
import java.util.UUID

/**
 * The `@PreAuthorize` on AdminAuditLogApi is permission-first, so holding `audit:read` is enough to
 * reach the controller — an extension worker included. Everything that keeps one worker out of
 * another's records therefore lives here, in code, and not in an annotation.
 *
 * These pin the two ways that can fail open: an unfiltered request being served instead of refused,
 * and a request for somebody else's farmer being served because only the caller's permission was
 * checked and not the subject's `createdBy`.
 */
class AdminAuditLogScopeTest {

    private lateinit var auditLogService: AuditLogService
    private lateinit var userDirectory: UserDirectory
    private lateinit var permissionChecker: PermissionChecker
    private lateinit var controller: AdminAuditLogController

    private val tenant = UUID.randomUUID()
    private val worker = CurrentUser(
        userId = UUID.randomUUID(),
        tenantId = tenant.toString(),
        email = "worker@example.test",
        roles = setOf("EXTENSION_WORKER"),
        sessionId = null,
    )

    @BeforeEach
    fun setUp() {
        auditLogService = mockk(relaxed = true)
        userDirectory = mockk()
        permissionChecker = mockk()
        controller = AdminAuditLogController(auditLogService, userDirectory, permissionChecker)
        coEvery { permissionChecker.hasAny(any<CurrentUser>(), *anyVararg()) } returns false
    }

    private fun farmer(id: UUID, createdBy: UUID?) = UserBrief(
        id = id,
        firstName = "Ada",
        lastName = "Okoye",
        email = "ada@example.test",
        createdBy = createdBy,
    )

    @Test
    fun `worker asking for the whole trail is refused rather than quietly narrowed`() = runTest {
        assertThrows(AccessDeniedException::class.java) {
            kotlinx.coroutines.runBlocking {
                controller.getAuditLogs(1, 15, null, null, null, worker)
            }
        }
    }

    @Test
    fun `worker cannot read the trail of a farmer somebody else registered`() = runTest {
        val subject = UUID.randomUUID()
        coEvery { userDirectory.findById(subject) } returns farmer(subject, createdBy = UUID.randomUUID())

        assertThrows(AccessDeniedException::class.java) {
            kotlinx.coroutines.runBlocking {
                controller.getAuditLogs(1, 15, subject.toString(), null, null, worker)
            }
        }
    }

    @Test
    fun `worker can read the trail of a farmer they registered`() = runTest {
        val subject = UUID.randomUUID()
        coEvery { userDirectory.findById(subject) } returns farmer(subject, createdBy = worker.userId)

        controller.getAuditLogs(1, 15, subject.toString(), null, null, worker)

        coVerify { auditLogService.getAuditLogs(1, 15, subject.toString(), null, null) }
    }

    @Test
    fun `a privileged caller is not scoped and may ask for everyone`() = runTest {
        coEvery { permissionChecker.hasAny(any<CurrentUser>(), *anyVararg()) } returns true

        controller.getAuditLogs(1, 15, null, null, null, worker)

        coVerify { auditLogService.getAuditLogs(1, 15, null, null, null) }
    }

    @Test
    fun `the per-user timeline is scoped the same way as the list`() = runTest {
        val subject = UUID.randomUUID()
        coEvery { userDirectory.findById(subject) } returns farmer(subject, createdBy = UUID.randomUUID())

        assertThrows(AccessDeniedException::class.java) {
            kotlinx.coroutines.runBlocking {
                controller.getUserActivity(subject, 20, worker)
            }
        }
    }
}

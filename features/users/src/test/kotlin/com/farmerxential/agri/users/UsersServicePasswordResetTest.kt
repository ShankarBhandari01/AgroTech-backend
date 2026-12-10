package com.farmerxential.agri.users

import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import com.farmerxential.agri.contracts.identity.AccountLifecycle
import com.farmerxential.agri.modules.users.domain.usecase.UsersServiceImpl
import com.farmerxential.agri.modules.users.dto.request.ResetUserPasswordRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.security.access.AccessDeniedException
import java.util.UUID

/**
 * Covers the two things an admin password reset must get right: the new password is stored as a
 * bcrypt hash (never plaintext), and the target user's sessions do not outlive the reset.
 */
class UsersServicePasswordResetTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var accountLifecycle: AccountLifecycle
    private lateinit var roleDirectory: com.farmerxential.agri.contracts.roles.RoleDirectory
    private lateinit var usersService: UsersServiceImpl

    private val tenantId = UUID.randomUUID()
    private val userId = UUID.randomUUID()
    private val existingUser = User(
        id = userId,
        tenantId = tenantId,
        firstName = "Ada",
        lastName = "Obi",
        email = "ada@example.com",
        phone = "08000000000",
        passwordHash = PasswordUtils.hashPassword("old-password")
    )

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        tenantResolver = mockk()
        accountLifecycle = mockk()
        roleDirectory = mockk()
        usersService = UsersServiceImpl(
            userRepository = userRepository,
            farmerRepository = mockk(relaxed = true),
            roleDirectory = roleDirectory,
            tenantResolver = tenantResolver,
            registerUserUseCase = mockk(relaxed = true),
            farmService = mockk(relaxed = true),
            extensionWorkerRepository = mockk(relaxed = true),
            reviewRequests = mockk(relaxed = true),
            officeUserProfileRepository = mockk(relaxed = true),
            regionDirectory = mockk(relaxed = true),
            specialtyDirectory = mockk(relaxed = true),
            permissionChecker = mockk(relaxed = true),
            accountLifecycle = accountLifecycle,
            mediaAttachments = mockk(relaxed = true),
            tenantDirectory = mockk(relaxed = true),
            notificationDispatcher = mockk(relaxed = true),
            objectMapper = mockk(relaxed = true),
            auditRecorder = mockk(relaxed = true)
        )
    }

    @Test
    fun `stores the new password as a bcrypt hash and revokes the user's sessions`() = runTest {
        coEvery { tenantResolver.resolve(any()) } returns tenantId
        coEvery { userRepository.findById(userId) } returns existingUser
        val saved = slot<User>()
        coEvery { userRepository.saveChanged(any(), capture(saved)) } answers { saved.captured }
        coEvery { accountLifecycle.revokeAllSessions(any()) } returns Unit

        usersService.resetUserPassword(tenantId.toString(), userId, ResetUserPasswordRequest("new-password"))

        val stored = saved.captured.passwordHash
        assertNotEquals("new-password", stored, "password must never be persisted in plaintext")
        assertTrue(PasswordUtils.verifyPassword("new-password", stored), "new password must verify")
        assertFalse(PasswordUtils.verifyPassword("old-password", stored), "old password must stop working")

        coVerify(exactly = 1) { accountLifecycle.revokeAllSessions(userId.toString()) }
    }

    @Test
    fun `refuses to delete your own account`() = runTest {
        coEvery { tenantResolver.resolve(any()) } returns tenantId
        coEvery { userRepository.findById(userId) } returns existingUser
        val self = CurrentUser(userId = userId, tenantId = tenantId.toString(), email = "ada@example.com", roles = setOf("SUPER_ADMIN"), sessionId = null)

        assertThrows<AccessDeniedException> {
            usersService.deleteUser(tenantId.toString(), userId, self)
        }
        coVerify(exactly = 0) { userRepository.delete(any()) }
    }

    @Test
    fun `refuses to delete a SUPER_ADMIN`() = runTest {
        val otherAdminId = UUID.randomUUID()
        coEvery { tenantResolver.resolve(any()) } returns tenantId
        coEvery { userRepository.findById(otherAdminId) } returns existingUser.copy(id = otherAdminId)
        coEvery { roleDirectory.findRoleNamesByUserId(otherAdminId) } returns flowOf("SUPER_ADMIN")
        val caller = CurrentUser(userId = userId, tenantId = tenantId.toString(), email = "me@example.com", roles = setOf("ADMIN"), sessionId = null)

        assertThrows<AccessDeniedException> {
            usersService.deleteUser(tenantId.toString(), otherAdminId, caller)
        }
        coVerify(exactly = 0) { userRepository.delete(any()) }
    }

    @Test
    fun `deletes an ordinary user`() = runTest {
        val farmerId = UUID.randomUUID()
        coEvery { tenantResolver.resolve(any()) } returns tenantId
        coEvery { userRepository.findById(farmerId) } returns existingUser.copy(id = farmerId)
        coEvery { roleDirectory.findRoleNamesByUserId(farmerId) } returns flowOf("FARMER")
        coEvery { userRepository.delete(any()) } returns Unit
        val caller = CurrentUser(userId = userId, tenantId = tenantId.toString(), email = "me@example.com", roles = setOf("ADMIN"), sessionId = null)

        usersService.deleteUser(tenantId.toString(), farmerId, caller)

        coVerify(exactly = 1) { userRepository.delete(any()) }
    }

    @Test
    fun `refuses to reset a user belonging to another tenant`() = runTest {
        coEvery { tenantResolver.resolve(any()) } returns UUID.randomUUID() // caller's tenant, not the user's
        coEvery { userRepository.findById(userId) } returns existingUser

        assertThrows<IllegalArgumentException> {
            usersService.resetUserPassword(UUID.randomUUID().toString(), userId, ResetUserPasswordRequest("new-password"))
        }

        coVerify(exactly = 0) { userRepository.saveChanged(any(), any()) }
        coVerify(exactly = 0) { accountLifecycle.revokeAllSessions(any()) }
    }
}

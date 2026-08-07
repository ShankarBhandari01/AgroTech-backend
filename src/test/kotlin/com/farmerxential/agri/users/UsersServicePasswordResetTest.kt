package com.farmerxential.agri.users

import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.service.DeviceSessionService
import com.farmerxential.agri.modules.users.domain.usecase.UsersServiceImpl
import com.farmerxential.agri.modules.users.dto.request.ResetUserPasswordRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

/**
 * Covers the two things an admin password reset must get right: the new password is stored as a
 * bcrypt hash (never plaintext), and the target user's sessions do not outlive the reset.
 */
class UsersServicePasswordResetTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var deviceSessionService: DeviceSessionService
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
        deviceSessionService = mockk()
        usersService = UsersServiceImpl(
            userRepository = userRepository,
            farmerRepository = mockk(relaxed = true),
            roleRepository = mockk(relaxed = true),
            tenantSettingsRepository = mockk(relaxed = true),
            tenantResolver = tenantResolver,
            registerUserUseCase = mockk(relaxed = true),
            farmService = mockk(relaxed = true),
            extensionWorkerRepository = mockk(relaxed = true),
            officeUserProfileRepository = mockk(relaxed = true),
            regionRepository = mockk(relaxed = true),
            specialtyRepository = mockk(relaxed = true),
            permissionChecker = mockk(relaxed = true),
            deviceSessionService = deviceSessionService,
            mediaService = mockk(relaxed = true),
            objectMapper = mockk(relaxed = true)
        )
    }

    @Test
    fun `stores the new password as a bcrypt hash and revokes the user's sessions`() = runTest {
        coEvery { tenantResolver.resolve(any()) } returns tenantId
        coEvery { userRepository.findById(userId) } returns existingUser
        val saved = slot<User>()
        coEvery { userRepository.save(capture(saved)) } answers { saved.captured }
        coEvery { deviceSessionService.revokeAllSessionsForUser(any()) } returns Unit

        usersService.resetUserPassword(tenantId.toString(), userId, ResetUserPasswordRequest("new-password"))

        val stored = saved.captured.passwordHash
        assertNotEquals("new-password", stored, "password must never be persisted in plaintext")
        assertTrue(PasswordUtils.verifyPassword("new-password", stored), "new password must verify")
        assertFalse(PasswordUtils.verifyPassword("old-password", stored), "old password must stop working")

        coVerify(exactly = 1) { deviceSessionService.revokeAllSessionsForUser(userId.toString()) }
    }

    @Test
    fun `refuses to reset a user belonging to another tenant`() = runTest {
        coEvery { tenantResolver.resolve(any()) } returns UUID.randomUUID() // caller's tenant, not the user's
        coEvery { userRepository.findById(userId) } returns existingUser

        assertThrows<IllegalArgumentException> {
            usersService.resetUserPassword(UUID.randomUUID().toString(), userId, ResetUserPasswordRequest("new-password"))
        }

        coVerify(exactly = 0) { userRepository.save(any()) }
        coVerify(exactly = 0) { deviceSessionService.revokeAllSessionsForUser(any()) }
    }
}

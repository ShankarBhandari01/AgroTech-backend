package com.farmerxential.agri.users

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import com.farmerxential.agri.modules.users.domain.usecase.UsersServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class UsersServiceTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var farmerRepository: FarmerRepositoryPort
    private lateinit var tenantSettingsRepository: TenantSettingsRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var registerUserUseCase: RegisterUserUseCase
    private lateinit var usersService: UsersService

    private val tenantIdHeader = "farmerxential-org"
    private val tenantId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        farmerRepository = mockk()
        tenantSettingsRepository = mockk()
        tenantResolver = mockk()
        registerUserUseCase = mockk()
        usersService = UsersServiceImpl(userRepository, farmerRepository, tenantSettingsRepository, tenantResolver, registerUserUseCase)

        coEvery { tenantResolver.resolve(tenantIdHeader) } returns tenantId
    }

    @Test
    fun `updateUser updates first name and returns updated user`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existingUser = User(
            id = userId,
            tenantId = tenantId,
            firstName = "Musa",
            lastName = "Adam",
            email = "musa@adamawa.ng",
            phone = "+2348012345678",
            passwordHash = "hashed"
        )
        val updatedUser = existingUser.copy(firstName = "Mustapha")

        coEvery { userRepository.findById(userId) } returns existingUser
        coEvery { userRepository.save(any()) } returns updatedUser

        // Act
        val result = usersService.updateUser(tenantIdHeader, userId, UpdateUserRequest(firstName = "Mustapha"))

        // Assert
        assertNotNull(result)
        assertEquals("Mustapha", result.firstName)

        coVerify(exactly = 1) { userRepository.save(any()) }
    }

    @Test
    fun `getUserById throws when the user belongs to a different tenant`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val otherTenantUser = User(
            id = userId,
            tenantId = UUID.randomUUID(),
            firstName = "Someone",
            lastName = "Else",
            email = "someone@else.ng",
            phone = "+2348099999999",
            passwordHash = "hashed"
        )
        coEvery { userRepository.findById(userId) } returns otherTenantUser

        // Act & Assert
        org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                usersService.getUserById(tenantIdHeader, userId)
            }
        }
    }

    @Test
    fun `updateUserStatus updates the user's status`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existingUser = User(
            id = userId,
            tenantId = tenantId,
            firstName = "Musa",
            lastName = "Adam",
            email = "musa@adamawa.ng",
            phone = "+2348012345678",
            passwordHash = "hashed",
            status = "active"
        )
        coEvery { userRepository.findById(userId) } returns existingUser
        coEvery { userRepository.save(any()) } answers { firstArg() }

        // Act
        val result = usersService.updateUserStatus(tenantIdHeader, userId, UpdateUserStatusRequest(status = "disabled"))

        // Assert
        assertEquals("disabled", result.status)
    }
}

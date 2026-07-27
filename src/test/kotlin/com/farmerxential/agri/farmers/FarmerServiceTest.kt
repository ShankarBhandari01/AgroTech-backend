package com.farmerxential.agri.farmers

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerRequest
import com.farmerxential.agri.modules.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.farmers.domain.usecase.FarmerServiceImpl
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class FarmerServiceTest {

    private lateinit var farmerRepository: FarmerRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var registerUserUseCase: RegisterUserUseCase
    private lateinit var farmerService: FarmerService

    @BeforeEach
    fun setUp() {
        farmerRepository = mockk()
        tenantResolver = mockk()
        registerUserUseCase = mockk()
        farmerService = FarmerServiceImpl(farmerRepository, tenantResolver, registerUserUseCase)
    }

    @Test
    fun `updateVerificationStatus updates profile to APPROVED`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existingProfile = Farmer(
            userId = userId,
            tenantId = UUID.randomUUID(),
            verificationStatus = "PENDING"
        )
        val updatedProfile = existingProfile.copy(verificationStatus = "APPROVED")

        coEvery { farmerRepository.findById(userId) } returns existingProfile
        coEvery { farmerRepository.update(any()) } returns updatedProfile

        // Act
        val result = farmerService.updateVerificationStatus(
            userId,
            UpdateFarmerStatusRequest(status = "APPROVED")
        )

        // Assert
        assertNotNull(result)
        assertEquals("APPROVED", result.verificationStatus)

        coVerify(exactly = 1) { farmerRepository.update(any()) }
    }

    @Test
    fun `createFarmer delegates to RegisterUserUseCase then reads back the created profile`() = runTest {
        // Arrange
        val tenantIdHeader = "farmerxential-org"
        val userId = UUID.randomUUID()
        val registeredUser = User(
            id = userId,
            tenantId = UUID.randomUUID(),
            firstName = "Jane",
            lastName = "Doe",
            email = "jane@example.com",
            phone = "1234567890",
            passwordHash = "hashed"
        )
        val request = CreateFarmerRequest(
            firstName = "Jane",
            lastName = "Doe",
            email = "jane@example.com",
            phone = "1234567890",
            password = "password123",
            profile = CreateFarmerProfileRequest(state = "Kaduna")
        )
        val savedProfile = Farmer(userId = userId, tenantId = registeredUser.tenantId, state = "Kaduna")

        coEvery { registerUserUseCase.execute(any(), tenantIdHeader) } returns registeredUser
        coEvery { farmerRepository.findByUserId(userId) } returns savedProfile

        // Act
        val result = farmerService.createFarmer(tenantIdHeader, request)

        // Assert
        assertEquals(userId, result.userId)
        assertEquals("Kaduna", result.state)
        coVerify(exactly = 1) { registerUserUseCase.execute(any(), tenantIdHeader) }
        coVerify(exactly = 1) { farmerRepository.findByUserId(userId) }
    }

    @Test
    fun `updateFarmerProfile merges provided fields onto existing profile`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existing = Farmer(userId = userId, tenantId = UUID.randomUUID(), state = "Kaduna", lga = "Zaria")
        val request = UpdateFarmerProfileRequest(lga = "Sabon Gari")

        coEvery { farmerRepository.findByUserId(userId) } returns existing
        coEvery { farmerRepository.update(any()) } answers { firstArg() }

        // Act
        val result = farmerService.updateFarmerProfile(userId, request)

        // Assert
        assertEquals("Kaduna", result.state)
        assertEquals("Sabon Gari", result.lga)
        coVerify(exactly = 1) { farmerRepository.update(any()) }
    }

    @Test
    fun `createFarmers creates every element in the list in parallel`() = runTest {
        // Arrange
        val tenantIdHeader = "farmerxential-org"
        val userIdA = UUID.randomUUID()
        val userIdB = UUID.randomUUID()

        fun userFor(id: UUID, email: String) = User(
            id = id,
            tenantId = UUID.randomUUID(),
            firstName = "Jane",
            lastName = "Doe",
            email = email,
            phone = "1234567890",
            passwordHash = "hashed"
        )

        val requestA = CreateFarmerRequest(
            firstName = "Jane", lastName = "Doe", email = "jane@example.com",
            phone = "1234567890", password = "password123",
            profile = CreateFarmerProfileRequest(state = "Kaduna")
        )
        val requestB = CreateFarmerRequest(
            firstName = "John", lastName = "Doe", email = "john@example.com",
            phone = "0987654321", password = "password123",
            profile = CreateFarmerProfileRequest(state = "Zamfara")
        )

        coEvery { registerUserUseCase.execute(any(), tenantIdHeader) } returnsMany listOf(
            userFor(userIdA, "jane@example.com"),
            userFor(userIdB, "john@example.com")
        )
        coEvery { farmerRepository.findByUserId(userIdA) } returns Farmer(userId = userIdA, tenantId = UUID.randomUUID(), state = "Kaduna")
        coEvery { farmerRepository.findByUserId(userIdB) } returns Farmer(userId = userIdB, tenantId = UUID.randomUUID(), state = "Zamfara")

        // Act
        val result = farmerService.createFarmers(tenantIdHeader, listOf(requestA, requestB))

        // Assert
        assertEquals(2, result.size)
        assertTrue(result.any { it.userId == userIdA && it.state == "Kaduna" })
        assertTrue(result.any { it.userId == userIdB && it.state == "Zamfara" })
        coVerify(exactly = 2) { registerUserUseCase.execute(any(), tenantIdHeader) }
    }

    @Test
    fun `deleteFarmer removes existing profile`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existing = Farmer(userId = userId, tenantId = UUID.randomUUID())

        coEvery { farmerRepository.findByUserId(userId) } returns existing
        coEvery { farmerRepository.deleteByUserId(userId) } returns Unit

        // Act
        farmerService.deleteFarmer(userId)

        // Assert
        coVerify(exactly = 1) { farmerRepository.deleteByUserId(userId) }
    }
}

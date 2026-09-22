package com.farmerxential.agri.extensionagents

import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.users.extensionagents.dto.request.CreateExtensionWorkerRequest
import com.farmerxential.agri.modules.users.extensionagents.dto.request.ExtensionWorkerProfileRequest
import com.farmerxential.agri.modules.users.extensionagents.domain.usecase.ExtensionWorkerService
import com.farmerxential.agri.modules.users.extensionagents.domain.usecase.ExtensionWorkerServiceImpl
import com.farmerxential.agri.modules.users.extensionagents.dto.request.UpdateExtensionWorkerRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class ExtensionWorkerServiceTest {

    private lateinit var repository: ExtensionWorkerRepositoryPort
    private lateinit var registerUserUseCase: RegisterUserUseCase
    private lateinit var service: ExtensionWorkerService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        registerUserUseCase = mockk()
        service = ExtensionWorkerServiceImpl(repository, registerUserUseCase)
    }

    @Test
    fun `createAgent delegates to RegisterUserUseCase then reads back the created profile`() = runTest {
        // Arrange
        val tenantIdHeader = "farmerxential-org"
        val userId = UUID.randomUUID()
        val regionId = UUID.randomUUID()
        val registeredUser = User(
            id = userId,
            tenantId = UUID.randomUUID(),
            firstName = "Field",
            lastName = "Agent",
            email = "field.agent@example.com",
            phone = "08055556666",
            passwordHash = "hashed"
        )
        val request = CreateExtensionWorkerRequest(
            firstName = "Field",
            lastName = "Agent",
            email = "field.agent@example.com",
            phone = "08055556666",
            password = "Password123!",
            userProfile = ExtensionWorkerProfileRequest(regionId = regionId, activeCases = 5)
        )
        val savedWorker = ExtensionWorker(id = UUID.randomUUID(), userId = userId, tenantId = registeredUser.tenantId, regionId = regionId, activeCases = 5)

        coEvery { registerUserUseCase.execute(any(), tenantIdHeader) } returns registeredUser
        coEvery { repository.findByUserId(userId) } returns savedWorker

        // Act
        val result = service.createAgent(tenantIdHeader, request)

        // Assert
        assertEquals(userId, result.userId)
        assertEquals(regionId, result.regionId)
        coVerify(exactly = 1) { registerUserUseCase.execute(any(), tenantIdHeader) }
    }

    @Test
    fun `updateWorker merges provided fields onto existing profile`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existing = ExtensionWorker(id = UUID.randomUUID(), userId = userId, tenantId = UUID.randomUUID(), regionId = UUID.randomUUID(), activeCases = 3)
        val newRegionId = UUID.randomUUID()

        coEvery { repository.findByUserId(userId) } returns existing
        coEvery { repository.update(any()) } answers { firstArg() }

        // Act
        val result = service.updateWorker(userId, UpdateExtensionWorkerRequest(regionId = newRegionId))

        // Assert
        assertEquals(newRegionId, result.regionId)
        assertEquals(3, result.activeCases)
    }

    @Test
    fun `deleteWorker removes existing profile`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val existing = ExtensionWorker(id = UUID.randomUUID(), userId = userId, tenantId = UUID.randomUUID(), regionId = UUID.randomUUID())

        coEvery { repository.findByUserId(userId) } returns existing
        coEvery { repository.deleteByUserId(userId) } returns Unit

        // Act
        service.deleteWorker(userId)

        // Assert
        coVerify(exactly = 1) { repository.deleteByUserId(userId) }
    }
}

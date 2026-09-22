package com.farmerxential.agri.farmers

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.users.farmers.domain.usecase.impl.FarmerServiceImpl
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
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
    private lateinit var userRepository: UserRepositoryPort
    private lateinit var farmService: FarmService
    private lateinit var farmerService: FarmerService

    @BeforeEach
    fun setUp() {
        farmerRepository = mockk()
        tenantResolver = mockk()
        registerUserUseCase = mockk()
        userRepository = mockk()
        farmService = mockk()
        farmerService = FarmerServiceImpl(farmerRepository, mockk(relaxed = true), tenantResolver, registerUserUseCase, userRepository, farmService, jacksonObjectMapper(), mockk(relaxed = true))
    }

    @Test
    fun `updateVerificationStatus updates profile to APPROVED`() = runTest {
        val userId = UUID.randomUUID()
        val existingProfile = Farmer(
            userId = userId,
            tenantId = UUID.randomUUID(),
            verificationStatus = "PENDING"
        )
        val updatedProfile = existingProfile.copy(verificationStatus = "APPROVED")

        coEvery { farmerRepository.findById(userId) } returns existingProfile
        coEvery { farmerRepository.update(any()) } returns updatedProfile
        // Approving syncs the account status to active; the user read is best-effort (skipped if absent).
        coEvery { userRepository.findById(userId) } returns null

        val result = farmerService.updateVerificationStatus(
            userId,
            UpdateFarmerStatusRequest(status = "APPROVED")
        )

        assertNotNull(result)
        assertEquals("APPROVED", result.verificationStatus)

        coVerify(exactly = 1) { farmerRepository.update(any()) }
    }

}

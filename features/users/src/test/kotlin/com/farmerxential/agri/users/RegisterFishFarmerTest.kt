package com.farmerxential.agri.users

import com.farmerxential.agri.contracts.tenant.TenantDirectory
import com.farmerxential.agri.contracts.tenant.TenantPolicy
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.users.farms.domain.model.FeedAffordability
import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.officeusers.domain.port.OfficeUserProfileRepositoryPort
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The framework's central claim, asserted: a fish farmer travels the SAME pipeline as a crop farmer.
 *
 * No fish-specific queue, no fish-specific task type, no branch anywhere in registration. If this
 * test ever needs a type-specific arrangement to pass, the thing §5 forbids has been built.
 */
class RegisterFishFarmerTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var roleRepository: RoleRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var tenantDirectory: TenantDirectory
    private lateinit var farmerRepository: FarmerRepositoryPort
    private lateinit var extensionWorkerRepository: ExtensionWorkerRepositoryPort
    private lateinit var officeUserProfileRepository: OfficeUserProfileRepositoryPort
    private lateinit var predictionService: PredictionService
    private lateinit var farmService: FarmService
    private lateinit var mediaService: MediaService
    private lateinit var useCase: RegisterUserUseCase

    private val tenantIdHeader = "farmerxential-org"
    private val tenantId = UUID.randomUUID()
    private val userId = UUID.randomUUID()

    private val pondFarmer = UpdateFarmerProfileRequest(
        farms = listOf(
            FarmRequest(
                state = "Bayelsa",
                productionType = "FISH",
                fish = FishUnit(
                    cultureSystem = FishUnit.CultureSystem.EARTHEN_POND,
                    unitCount = 2,
                    species = listOf(FishUnit.Species.CATFISH),
                    feedAffordability = FeedAffordability.STRUGGLING
                )
            )
        )
    )

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        roleRepository = mockk()
        tenantResolver = mockk()
        tenantDirectory = mockk()
        farmerRepository = mockk()
        extensionWorkerRepository = mockk()
        officeUserProfileRepository = mockk()
        predictionService = mockk()
        farmService = mockk()
        mediaService = mockk()

        coEvery { farmService.saveFarmsForFarmer(any(), any(), any()) } returns emptyList()
        coEvery { mediaService.promote(any(), any(), any()) } returns null

        useCase = RegisterUserUseCase(
            userRepository, roleRepository, tenantResolver, tenantDirectory,
            farmerRepository, mockk(relaxed = true), farmService, extensionWorkerRepository,
            officeUserProfileRepository, predictionService, mediaService,
            mockk(relaxed = true),
            mockk<com.farmerxential.agri.modules.auth.domain.usecase.ReferenceNumberService>().also {
                coEvery { it.generate(any(), any()) } returns "FX-FRM-000002"
            },
            jacksonObjectMapper(),
            jakarta.validation.Validation.buildDefaultValidatorFactory().validator,
            mockk(relaxed = true),
            mockk(relaxed = true)
        )

        val newUser = User(
            id = userId, tenantId = tenantId, firstName = "Ebi", lastName = "Preye",
            email = "ebi@example.com", phone = "777", passwordHash = "hashed"
        )
        coEvery { tenantResolver.resolve(tenantIdHeader) } returns tenantId
        coEvery { userRepository.findByTenantIdAndEmail(tenantId, any()) } returns null
        coEvery { userRepository.findByTenantIdAndPhone(tenantId, any()) } returns null
        coEvery { userRepository.save(any()) } returns newUser
        coEvery { userRepository.findById(userId) } returns newUser
        coEvery { userRepository.saveChanged(any(), any()) } answers { secondArg() }
        coEvery { roleRepository.findByTenantIdAndName(any(), RoleEnum.FARMER.name) } returns
            Role(id = UUID.randomUUID(), tenantId = tenantId, name = "FARMER")
        coEvery { roleRepository.assignUserRole(any(), any()) } returns Unit
        coEvery { tenantDirectory.policyFor(tenantId) } returns
            TenantPolicy(autoApproveFarmers = false, sessionTimeoutMins = 60)
        coEvery { farmerRepository.create(any()) } answers { it.invocation.args[0] as Farmer }
        coEvery { predictionService.enqueueFarmerPrediction(any(), any()) } returns "job-1"
    }

    private suspend fun register() = useCase.execute(
        RegisterUserRequest(
            firstName = "Ebi", lastName = "Preye", email = "ebi@example.com", phone = "777",
            password = "pw", roles = listOf(RoleEnum.FARMER.name), userProfile = pondFarmer
        ),
        tenantIdHeader
    )

    @Test
    fun `a farmer whose only unit is a pond passes the same staging gate`() = runTest {
        val saved = slot<Farmer>()
        coEvery { farmerRepository.create(capture(saved)) } answers { saved.captured }

        register()

        assertThat(saved.captured.verificationStatus).isEqualTo("PENDING")
    }

    @Test
    fun `a farmer whose only unit is a pond still reaches the scorer`() = runTest {
        // Auto-approved for this case only. Scoring is gated on APPROVED in RegisterUserUseCase, and
        // the claim under test is that the PRODUCTION TYPE does not decide who gets scored — not
        // that a pending farmer does. Leaving the setUp policy in place would test the gate instead,
        // which the staging-gate case above already covers.
        coEvery { tenantDirectory.policyFor(tenantId) } returns
            TenantPolicy(autoApproveFarmers = true, sessionTimeoutMins = 60)

        register()

        // The line that makes "one system, multiple farming types" true rather than aspirational.
        coVerify(exactly = 1) { predictionService.enqueueFarmerPrediction(tenantId.toString(), userId) }
    }

    @Test
    fun `the pond's type and details survive the registration payload`() = runTest {
        val forwarded = slot<List<FarmRequest>>()
        coEvery { farmService.saveFarmsForFarmer(any(), any(), capture(forwarded)) } returns emptyList()

        register()

        assertThat(forwarded.captured).singleElement().satisfies({
            assertThat(it.productionType).isEqualTo("FISH")
            assertThat(it.fish?.cultureSystem).isEqualTo(FishUnit.CultureSystem.EARTHEN_POND)
        })
    }
}

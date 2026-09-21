package com.farmerxential.agri.users

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.contracts.tenant.TenantDirectory
import com.farmerxential.agri.contracts.tenant.TenantPolicy
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.users.extensionagents.dto.request.ExtensionWorkerProfileRequest
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.users.officeusers.domain.port.OfficeUserProfileRepositoryPort
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.media.domain.model.MediaOwner

class RegisterUserUseCaseTest {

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
    private lateinit var eventPublisher: org.springframework.context.ApplicationEventPublisher
    private lateinit var referenceNumberService: com.farmerxential.agri.modules.auth.domain.usecase.ReferenceNumberService
    private lateinit var useCase: RegisterUserUseCase

    private val tenantIdHeader = "farmerxential-org"
    private val tenantId = UUID.randomUUID()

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
        eventPublisher = mockk(relaxed = true)
        referenceNumberService = mockk()
        coEvery { farmService.saveFarmsForFarmer(any(), any(), any()) } returns emptyList()
        coEvery { mediaService.promote(any(), any(), any()) } returns null
        coEvery { referenceNumberService.generate(any(), any()) } returns "FX-FRM-000001"

        useCase = RegisterUserUseCase(
            userRepository, roleRepository, tenantResolver, tenantDirectory,
            farmerRepository, mockk(relaxed = true), farmService, extensionWorkerRepository,
            officeUserProfileRepository, predictionService, mediaService, eventPublisher,
            referenceNumberService,
            jacksonObjectMapper(),
            jakarta.validation.Validation.buildDefaultValidatorFactory().validator,
            // Neither guard runs unless the caller passes a draftId / Idempotency-Key, which these
            // tests do not — they cover plain registration. The guards have their own tests in
            // RegistrationSubmitGuardsTest.
            mockk(relaxed = true),
            mockk(relaxed = true)
        )

        coEvery { tenantResolver.resolve(tenantIdHeader) } returns tenantId
        coEvery { userRepository.findByTenantIdAndEmail(tenantId, any()) } returns null
        coEvery { userRepository.findByTenantIdAndPhone(tenantId, any()) } returns null
    }

    @Test
    fun `execute throws when email is already taken`() = runTest {
        coEvery { userRepository.findByTenantIdAndEmail(tenantId, "taken@example.com") } returns mockk()

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                useCase.execute(
                    RegisterUserRequest<Unit>(
                        firstName = "A", lastName = "B", email = "taken@example.com",
                        phone = "111", password = "pw", roles = listOf(RoleEnum.FARMER.name)
                    ),
                    tenantIdHeader
                )
            }
        }
    }

    @Test
    fun `execute throws when phone is already taken`() = runTest {
        coEvery { userRepository.findByTenantIdAndPhone(tenantId, "222") } returns mockk()

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                useCase.execute(
                    RegisterUserRequest<Unit>(
                        firstName = "A", lastName = "B", email = "new@example.com",
                        phone = "222", password = "pw", roles = listOf(RoleEnum.FARMER.name)
                    ),
                    tenantIdHeader
                )
            }
        }
    }

    @Test
    fun `execute creates a FARMER profile but holds the prediction until approval`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val roleId = UUID.randomUUID()
        val newUser = User(
            id = userId, tenantId = tenantId, firstName = "Jane", lastName = "Doe",
            email = "jane@example.com", phone = "333", passwordHash = "hashed"
        )
        coEvery { userRepository.save(any()) } returns newUser
        // Pending (non-auto-approved) farmer: the flow re-reads the user to disable the account and to
        // build the review-notification name.
        coEvery { userRepository.findById(userId) } returns newUser
        // The disable writes status alone now, not the whole row.
        coEvery { userRepository.saveChanged(any(), any()) } answers { secondArg() }
        coEvery { roleRepository.findByTenantIdAndName(any(), RoleEnum.FARMER.name) } returns Role(id = roleId, tenantId = tenantId, name = "FARMER")
        coEvery { roleRepository.assignUserRole(any(), any()) } returns Unit
        coEvery { tenantDirectory.policyFor(tenantId) } returns TenantPolicy(autoApproveFarmers = false, sessionTimeoutMins = 60)
        coEvery { farmerRepository.create(any()) } answers {
            (it.invocation.args[0] as Farmer)
        }
        coEvery { predictionService.enqueueFarmerPrediction(tenantId.toString(), userId) } returns "job-1"

        // Act
        val result = useCase.execute(
            RegisterUserRequest(
                firstName = "Jane", lastName = "Doe", email = "jane@example.com", phone = "333",
                password = "pw", roles = listOf(RoleEnum.FARMER.name),
                userProfile = UpdateFarmerProfileRequest(farms = listOf(FarmRequest(state = "Kaduna")))
            ),
            tenantIdHeader
        )

        // Assert
        assertEquals(userId, result.id)
        coVerify(exactly = 1) { roleRepository.assignUserRole(userId, roleId) }
        coVerify(exactly = 1) { farmerRepository.create(any()) }
        // Not scored while PENDING: an unverified farmer's risk score would be computed from
        // details nobody has checked, and shown next to farmers whose details were. The approval
        // path below is what releases it.
        coVerify(exactly = 0) { predictionService.enqueueFarmerPrediction(any(), any()) }
    }

    @Test
    fun `execute auto-approves the farmer when tenant settings allow it`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val newUser = User(
            id = userId, tenantId = tenantId, firstName = "Jane", lastName = "Doe",
            email = "jane2@example.com", phone = "444", passwordHash = "hashed"
        )
        coEvery { userRepository.save(any()) } returns newUser
        coEvery { roleRepository.findByTenantIdAndName(any(), RoleEnum.FARMER.name) } returns Role(id = UUID.randomUUID(), tenantId = tenantId, name = "FARMER")
        coEvery { roleRepository.assignUserRole(any(), any()) } returns Unit
        coEvery { tenantDirectory.policyFor(tenantId) } returns TenantPolicy(autoApproveFarmers = true, sessionTimeoutMins = 60)
        val savedSlot = mutableListOf<Farmer>()
        coEvery { farmerRepository.create(capture(savedSlot)) } answers { savedSlot.last() }
        coEvery { predictionService.enqueueFarmerPrediction(any(), any()) } returns "job-1"

        // Act
        useCase.execute(
            RegisterUserRequest(
                firstName = "Jane", lastName = "Doe", email = "jane2@example.com", phone = "444",
                password = "pw", roles = listOf(RoleEnum.FARMER.name),
                userProfile = UpdateFarmerProfileRequest()
            ),
            tenantIdHeader
        )

        // Assert
        assertEquals("APPROVED", savedSlot.last().verificationStatus)
        // The other side of the gate asserted above: approval is what releases the farmer to the
        // scorer, so this is the only registration path that enqueues one.
        coVerify(exactly = 1) { predictionService.enqueueFarmerPrediction(tenantId.toString(), userId) }
    }

    @Test
    fun `execute creates an EXTENSION_WORKER profile with regionId and ignores active_cases`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val regionId = UUID.randomUUID()
        val newUser = User(
            id = userId, tenantId = tenantId, firstName = "Field", lastName = "Agent",
            email = "agent@example.com", phone = "555", passwordHash = "hashed"
        )
        coEvery { userRepository.save(any()) } returns newUser
        coEvery { roleRepository.findByTenantIdAndName(any(), RoleEnum.EXTENSION_WORKER.name) } returns Role(id = UUID.randomUUID(), tenantId = tenantId, name = "EXTENSION_WORKER")
        coEvery { roleRepository.assignUserRole(any(), any()) } returns Unit
        val savedWorkerSlot = mutableListOf<ExtensionWorker>()
        coEvery { extensionWorkerRepository.create(capture(savedWorkerSlot)) } answers {
            savedWorkerSlot.last().copy(id = UUID.randomUUID())
        }
        coEvery { extensionWorkerRepository.assignSpecialty(any(), any()) } returns Unit

        // Act — matches the real wire payload: snake_case "active_cases"
        useCase.execute(
            RegisterUserRequest(
                firstName = "Field", lastName = "Agent", email = "agent@example.com", phone = "555",
                password = "pw", roles = listOf(RoleEnum.EXTENSION_WORKER.name),
                userProfile = ExtensionWorkerProfileRequest(regionId = regionId, activeCases = 7)
            ),
            tenantIdHeader
        )

        // Assert
        assertEquals(regionId, savedWorkerSlot.last().regionId)
        // activeCases is NOT taken from the request any more. It was a hand-maintained integer that
        // nothing incremented — the workers report read it and drew zeros, and now counts farmers
        // registered instead. The request field is still accepted (7 above) and deliberately ignored,
        // so an old client cannot write a number that will never again be true.
        assertEquals(0, savedWorkerSlot.last().activeCases)
    }

    @Test
    fun `execute skips profile creation for unknown roles without failing registration`() = runTest {
        // Arrange
        val userId = UUID.randomUUID()
        val newUser = User(
            id = userId, tenantId = tenantId, firstName = "Guest", lastName = "User",
            email = "guest@example.com", phone = "666", passwordHash = "hashed"
        )
        coEvery { userRepository.save(any()) } returns newUser
        coEvery { roleRepository.findByTenantIdAndName(any(), "GUEST") } returns null

        // Act
        val result = useCase.execute(
            RegisterUserRequest<Unit>(
                firstName = "Guest", lastName = "User", email = "guest@example.com", phone = "666",
                password = "pw", roles = listOf("GUEST")
            ),
            tenantIdHeader
        )

        // Assert
        assertEquals(userId, result.id)
        coVerify(exactly = 0) { roleRepository.assignUserRole(any(), any()) }
    }

    @Test
    fun `execute adopts the verification documents a registration names`() = runTest {
        // Arrange — the ordinary pending-farmer path, as in the FARMER profile test above.
        val userId = UUID.randomUUID()
        val newUser = User(
            id = userId, tenantId = tenantId, firstName = "Musa", lastName = "Bello",
            email = "musa@example.com", phone = "777", passwordHash = "hashed"
        )
        coEvery { userRepository.save(any()) } returns newUser
        coEvery { userRepository.findById(userId) } returns newUser
        coEvery { userRepository.saveChanged(any(), any()) } answers { secondArg() }
        coEvery { roleRepository.findByTenantIdAndName(any(), RoleEnum.FARMER.name) } returns
            Role(id = UUID.randomUUID(), tenantId = tenantId, name = "FARMER")
        coEvery { roleRepository.assignUserRole(any(), any()) } returns Unit
        coEvery { tenantDirectory.policyFor(tenantId) } returns TenantPolicy(autoApproveFarmers = false, sessionTimeoutMins = 60)
        coEvery { farmerRepository.create(any()) } answers { it.invocation.args[0] as Farmer }
        coEvery { predictionService.enqueueFarmerPrediction(any(), any()) } returns "job-1"

        // Act — the list a resubmitted form actually sends: the same key twice (the worker
        // re-attached after a rejection) and a blank one from an empty row.
        useCase.execute(
            RegisterUserRequest(
                firstName = "Musa", lastName = "Bello", email = "musa@example.com", phone = "777",
                password = "pw", roles = listOf(RoleEnum.FARMER.name),
                userProfile = UpdateFarmerProfileRequest(
                    verificationDocuments = listOf("doc-nin", "", "doc-nin", "doc-title")
                )
            ),
            tenantIdHeader
        )

        // Assert — each named document is attributed to the farmer it is about. Without this the
        // staging sweep reclaims them a day later and the reviewer opens an empty record.
        // `exactly = 1` for a key listed twice is the idempotence a resubmit depends on.
        coVerify(exactly = 1) { mediaService.promote("doc-nin", MediaOwner.USER, userId) }
        coVerify(exactly = 1) { mediaService.promote("doc-title", MediaOwner.USER, userId) }
        coVerify(exactly = 0) { mediaService.promote("", any(), any()) }
    }

    @Test
    fun `execute assigns the generated reference number to the saved user`() = runTest {
        val userId = UUID.randomUUID()
        val slot = io.mockk.slot<com.farmerxential.agri.modules.auth.domain.model.User>()
        coEvery { userRepository.save(capture(slot)) } answers { slot.captured.copy(id = userId) }
        coEvery { roleRepository.findByTenantIdAndName(any(), any()) } returns null   // skip role/profile side-effects

        useCase.execute(
            RegisterUserRequest<Unit>(
                firstName = "Jane", lastName = "Doe", email = "jane3@example.com",
                phone = "555", password = "pw", roles = listOf(RoleEnum.FARMER.name)
            ),
            tenantIdHeader
        )

        assertEquals("FX-FRM-000001", slot.captured.referenceNo)
    }
}

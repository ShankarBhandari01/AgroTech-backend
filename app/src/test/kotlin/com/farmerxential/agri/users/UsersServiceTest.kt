package com.farmerxential.agri.users

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import com.farmerxential.agri.modules.users.domain.usecase.UsersServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.time.LocalDateTime
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID
import com.farmerxential.agri.modules.media.domain.usecase.MediaService

class UsersServiceTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var farmerRepository: FarmerRepositoryPort
    private lateinit var roleRepository: RoleRepositoryPort
    private lateinit var tenantSettingsRepository: TenantSettingsRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var registerUserUseCase: RegisterUserUseCase
    private lateinit var farmService: com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
    private lateinit var extensionWorkerRepository: com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
    private lateinit var officeUserProfileRepository: com.farmerxential.agri.modules.users.officeusers.domain.port.OfficeUserProfileRepositoryPort
    private lateinit var regionRepository: com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
    private lateinit var specialtyRepository: com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
    private lateinit var permissionChecker: com.farmerxential.agri.core.security.PermissionChecker
    private lateinit var mediaService: com.farmerxential.agri.modules.media.domain.usecase.MediaService
    private lateinit var objectMapper: com.fasterxml.jackson.databind.ObjectMapper
    private lateinit var usersService: UsersService

    private val tenantIdHeader = "farmerxential-org"
    private val tenantId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        farmerRepository = mockk()
        roleRepository = mockk()
        tenantSettingsRepository = mockk()
        tenantResolver = mockk()
        registerUserUseCase = mockk()
        farmService = mockk()
        extensionWorkerRepository = mockk()
        officeUserProfileRepository = mockk()
        regionRepository = mockk()
        specialtyRepository = mockk()
        permissionChecker = mockk()
        mediaService = mockk()
        objectMapper = com.fasterxml.jackson.module.kotlin.jacksonObjectMapper()
        usersService = UsersServiceImpl(userRepository, farmerRepository, roleRepository, tenantSettingsRepository, tenantResolver, registerUserUseCase, mockk(relaxed = true), farmService, extensionWorkerRepository, officeUserProfileRepository, regionRepository, specialtyRepository, permissionChecker, mockk(relaxed = true), mediaService, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), objectMapper, mockk(relaxed = true))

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
        coEvery { userRepository.saveChanged(any(), any()) } returns updatedUser
        // updateUser reconciles roles: no roles requested here, so it just reads the current set.
        every { roleRepository.findRoleNamesByUserId(userId) } returns flowOf()

        // Act
        val result = usersService.updateUser(tenantIdHeader, userId, UpdateUserRequest(firstName = "Mustapha"))

        // Assert
        assertNotNull(result)
        assertEquals("Mustapha", result.firstName)

        coVerify(exactly = 1) { userRepository.saveChanged(any(), any()) }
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
            usersService.getUserById(tenantIdHeader, userId)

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
        coEvery { userRepository.saveChanged(any(), any()) } answers { secondArg() }

        // Act
        val result = usersService.updateUserStatus(tenantIdHeader, userId, UpdateUserStatusRequest(status = "disabled"))

        // Assert
        assertEquals("disabled", result.status)
    }

    @Test
    fun `getAllUsersPaginated enriches each user with role names in one batched lookup`() = runTest {
        val u1 = UUID.randomUUID()
        val u2 = UUID.randomUUID()
        fun mk(id: UUID, first: String) = User(
            id = id, tenantId = tenantId, firstName = first, lastName = "X",
            email = "$first@x.com", phone = "0800", passwordHash = "hash"
        )

        every { userRepository.findAllByTenantFiltered(tenantId, null, null, null, null, null, null, null, 10, 0) } returns
            flowOf(mk(u1, "Ada"), mk(u2, "Bem"))
        coEvery { userRepository.countAllByTenantFiltered(tenantId, null, null, null, null, null, null) } returns 2
        every { roleRepository.findRoleNamesByUserIds(any()) } returns
            flowOf(u1 to "ADMIN", u1 to "SUPER_ADMIN", u2 to "FARMER")
        // u2 is a FARMER, so the row is enriched with a farmer summary (profile + farms).
        coEvery { farmerRepository.findByUserId(u2) } returns null
        coEvery { farmService.listFarmsForFarmer(u2) } returns emptyList()

        val page = usersService.getAllUsersPaginated(tenantIdHeader, null, null, 1, 10, null)

        assertEquals(2, page.data.size)
        assertEquals(setOf("ADMIN", "SUPER_ADMIN"), page.data.first { it.firstName == "Ada" }.roles.map { it.name }.toSet())
        assertEquals(listOf("FARMER"), page.data.first { it.firstName == "Bem" }.roles.map { it.name })
    }

    // NOTE: the two `getRankedFarmersAdmin` tests that lived here were removed during the Farm/Farmer
    // normalization. That method had already been dropped from UsersServiceImpl (the ranked-farmers
    // read now lives in FarmerService.getRankedFarmersPaginated, which returns a typed farms array);
    // the tests referenced the deleted method and the pre-split flat RankedFarmerResponse shape.
    // Re-add equivalent coverage against FarmerService if desired.
}

package com.farmerxential.agri.tenant

import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.roles.RoleDirectory
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantManageRequest
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantCodeAllocator
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantOrigin
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class TenantServiceTest {

    private lateinit var tenantRepository: TenantRepositoryPort
    private lateinit var roleDirectory: RoleDirectory

    private val platformTenantId = UUID.randomUUID()
    private lateinit var tenantService: TenantService

    @BeforeEach
    fun setUp() {
        tenantRepository = mockk()
        roleDirectory = mockk()
        // Seeding succeeds unless a test says otherwise; createTenant throws when it returns 0.
        coEvery { roleDirectory.seedRolesForTenant(any(), any()) } returns 5
        // The role template now comes from the PLATFORM tenant this module looks up itself, rather
        // than from a sub-select inside the roles module's own SQL.
        coEvery { tenantRepository.findFirstByType(TenantType.PLATFORM.name) } returns
            Tenant(id = platformTenantId, name = "Platform", slug = "platform", code = "PLAT")
        tenantService = TenantServiceImpl(
            tenantRepository = tenantRepository,
            userDirectory = mockk<UserDirectory>(),
            tenantSettingsRepository = mockk<TenantSettingsRepositoryPort>(),
            roleDirectory = roleDirectory,
            purgeParticipants = emptyList(),
            // A real allocator over the same mocked repository, not a mock of it: the code-derivation
            // assertions below are about what gets allocated, and stubbing the allocator would leave
            // them asserting the stub.
            tenantCodeAllocator = TenantCodeAllocator(tenantRepository),
        )
    }

    private fun stubInsert() {
        coEvery {
            tenantRepository.insertTenant(any(), any(), any(), any(), any(), any(), any())
        } answers {
            Tenant(id = UUID.randomUUID(), name = firstArg(), slug = secondArg(), code = thirdArg())
        }
    }

    @Test
    fun `createTenant derives a unique code from the slug when none supplied`() = runTest {
        val name = "Kaduna Agriculture Board"
        val slug = "kaduna-agri"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        stubInsert()

        val result = tenantService.createTenant(CreateTenantRequest(name = name, slug = slug))

        assertEquals("KADU", result.code)   // upper(alnum(slug))[:4]
        coVerify(exactly = 1) {
            tenantRepository.insertTenant(name, slug, "KADU", any(), any(), any(), any())
        }
    }

    @Test
    fun `createTenant suffixes the code on collision`() = runTest {
        val slug = "kaduna-two"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        // "KADU" taken, "KADU1" free
        coEvery { tenantRepository.findByCode("KADU") } returns
            Tenant(id = UUID.randomUUID(), name = "x", slug = "x", code = "KADU")
        coEvery { tenantRepository.findByCode("KADU1") } returns null
        stubInsert()

        val result = tenantService.createTenant(CreateTenantRequest(name = "Kaduna Two", slug = slug))

        assertEquals("KADU1", result.code)
    }

    @Test
    fun `createTenant rejects an explicit code already in use`() = runTest {
        val slug = "lagos-agri"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode("FX") } returns
            Tenant(id = UUID.randomUUID(), name = "x", slug = "x", code = "FX")

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                tenantService.createTenant(CreateTenantRequest(name = "Lagos", slug = slug, code = "FX"))
            }
        }
    }

    /**
     * The reason createTenant seeds roles at all: a tenant with none is unusable, because nobody in
     * it can be assigned one. Left to a later step it is the kind of thing that gets forgotten.
     */
    @Test
    fun `createTenant seeds the role set for the new tenant`() = runTest {
        val slug = "abuja-agri"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        stubInsert()

        val result = tenantService.createTenant(CreateTenantRequest(name = "Abuja Agri", slug = slug))

        coVerify(exactly = 1) { roleDirectory.seedRolesForTenant(result.id!!, platformTenantId) }
    }

    @Test
    fun `createTenant fails loudly when no roles could be seeded`() = runTest {
        val slug = "kano-agri"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        coEvery { roleDirectory.seedRolesForTenant(any(), any()) } returns 0
        stubInsert()

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking {
                tenantService.createTenant(CreateTenantRequest(name = "Kano Agri", slug = slug))
            }
        }
    }

    /**
     * A second PLATFORM tenant is a second estate owner: its admins pass Authz.PLATFORM_OWNER over
     * everyone else's data. The UI no longer offers the option, which is exactly why this has to be
     * refused here as well.
     */
    @Test
    fun `createTenant refuses to mint a second PLATFORM tenant`() = runTest {
        val slug = "not-the-platform"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        stubInsert()

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                tenantService.createTenant(
                    CreateTenantRequest(name = "Not The Platform", slug = slug, type = TenantType.PLATFORM)
                )
            }
        }
        coVerify(exactly = 0) { tenantRepository.insertTenant(any(), any(), any(), any(), any(), any(), any()) }
    }

    /** The same escalation, one PATCH later: create as COMPANY, then promote. */
    @Test
    fun `updateTenant refuses to promote an existing organisation to PLATFORM`() = runTest {
        val id = UUID.randomUUID()
        coEvery { tenantRepository.findById(id) } returns
            Tenant(id = id, name = "Kaduna", slug = "kaduna", code = "KADU", type = TenantType.COMPANY)

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                tenantService.updateTenant(id, UpdateTenantManageRequest(type = TenantType.PLATFORM))
            }
        }
        coVerify(exactly = 0) {
            tenantRepository.updateTenantRow(any(), any(), any(), any(), any(), any(), any())
        }
    }

    /** But the platform tenant itself stays editable — renaming it re-sends its own type. */
    @Test
    fun `updateTenant still allows editing the tenant that is already PLATFORM`() = runTest {
        val id = UUID.randomUUID()
        val platform = Tenant(id = id, name = "farmerxential", slug = "farmerxential-org", code = "FX", type = TenantType.PLATFORM)
        coEvery { tenantRepository.findById(id) } returns platform
        coEvery {
            tenantRepository.updateTenantRow(any(), any(), any(), any(), any(), any(), any())
        } answers { platform.copy(name = secondArg()) }

        val result = tenantService.updateTenant(id, UpdateTenantManageRequest(name = "FarmerXential", type = TenantType.PLATFORM))

        assertEquals("FarmerXential", result.name)
    }

    /**
     * Everything SELF_REGISTERED decides, in one place — because the point of folding the two
     * creates into one was that these three can no longer disagree with each other.
     */
    @Test
    fun `a self-registered organisation lands PENDING, gets no say in its code, and is told nothing`() = runTest {
        val slug = "kaduna-agri"
        val statusSlot = slot<String>()
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        coEvery {
            tenantRepository.insertTenant(any(), any(), any(), capture(statusSlot), any(), any(), any())
        } answers { Tenant(id = UUID.randomUUID(), name = firstArg(), slug = secondArg(), code = thirdArg()) }

        // The form carries a code; a public caller does not get to claim one.
        val result = tenantService.createTenant(
            CreateTenantRequest(name = "Kaduna Agri", slug = slug, code = "MINE"),
            TenantOrigin.SELF_REGISTERED,
        )

        assertEquals(TenantStatus.PENDING.name, statusSlot.captured)
        assertEquals("KADU", result.code)   // derived from the slug, not the code that was asked for

        // And a clash tells an anonymous visitor nothing about which names are taken.
        coEvery { tenantRepository.findBySlug(slug) } returns
            Tenant(id = UUID.randomUUID(), name = "x", slug = slug, code = "KADU")
        val error = assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                tenantService.createTenant(
                    CreateTenantRequest(name = "Kaduna Agri", slug = slug),
                    TenantOrigin.SELF_REGISTERED,
                )
            }
        }
        assertEquals("An organisation with this name is already registered", error.message)
    }

    @Test
    fun `a provisioned organisation lands ACTIVE`() = runTest {
        val slug = "kano-board"
        val statusSlot = slot<String>()
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        coEvery {
            tenantRepository.insertTenant(any(), any(), any(), capture(statusSlot), any(), any(), any())
        } answers { Tenant(id = UUID.randomUUID(), name = firstArg(), slug = secondArg(), code = thirdArg()) }

        tenantService.createTenant(CreateTenantRequest(name = "Kano Board", slug = slug))

        assertEquals(TenantStatus.ACTIVE.name, statusSlot.captured)
    }
}

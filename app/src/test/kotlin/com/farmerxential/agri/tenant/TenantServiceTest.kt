package com.farmerxential.agri.tenant

import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class TenantServiceTest {

    private lateinit var tenantRepository: TenantRepositoryPort
    private lateinit var tenantService: TenantService

    @BeforeEach
    fun setUp() {
        tenantRepository = mockk()
        tenantService = TenantServiceImpl(tenantRepository)
    }

    @Test
    fun `createTenant derives a unique code from the slug when none supplied`() = runTest {
        val name = "Kaduna Agriculture Board"
        val slug = "kaduna-agri"
        val codeSlot = slot<String>()
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        coEvery {
            tenantRepository.insertTenant(name, slug, capture(codeSlot), any(), any())
        } answers { Tenant(id = UUID.randomUUID(), name = name, slug = slug, code = codeSlot.captured) }

        val result = tenantService.createTenant(CreateTenantRequest(name, slug))

        assertEquals("KADU", result.code)   // upper(alnum(slug))[:4]
        coVerify(exactly = 1) { tenantRepository.insertTenant(name, slug, "KADU", any(), any()) }
    }

    @Test
    fun `createTenant suffixes the code on collision`() = runTest {
        val name = "Kaduna Two"
        val slug = "kaduna-two"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        // "KADU" taken, "KADU1" free
        coEvery { tenantRepository.findByCode("KADU") } returns
            Tenant(id = UUID.randomUUID(), name = "x", slug = "x", code = "KADU")
        coEvery { tenantRepository.findByCode("KADU1") } returns null
        coEvery { tenantRepository.insertTenant(any(), any(), any(), any(), any()) } answers {
            Tenant(id = UUID.randomUUID(), name = name, slug = slug, code = thirdArg())
        }

        val result = tenantService.createTenant(CreateTenantRequest(name, slug))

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
                tenantService.createTenant(CreateTenantRequest("Lagos", slug, code = "FX"))
            }
        }
    }
}

package com.farmerxential.agri.tenant

import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
    fun `createTenant creates new tenant when slug is unique`() = runTest {
        // Arrange
        val name = "Kaduna Agriculture Board"
        val slug = "kaduna-agri"
        val mockTenant = Tenant(id = UUID.randomUUID(), name = name, slug = slug)

        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.insertTenant(any(), any(), any(), any()) } returns mockTenant

        // Act
        val result = tenantService.createTenant(CreateTenantRequest(name, slug))

        // Assert
        assertNotNull(result)
        assertEquals(slug, result.slug)

        coVerify(exactly = 1) { tenantRepository.insertTenant(any(), any(), any(), any()) }
    }
}

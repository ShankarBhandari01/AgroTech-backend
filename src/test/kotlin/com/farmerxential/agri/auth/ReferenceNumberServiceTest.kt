package com.farmerxential.agri.auth

import com.farmerxential.agri.modules.auth.data.repository.ReferenceCounterRepository
import com.farmerxential.agri.modules.auth.usecases.ReferenceNumberService
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class ReferenceNumberServiceTest {

    private lateinit var counters: ReferenceCounterRepository
    private lateinit var tenants: TenantRepositoryPort
    private lateinit var service: ReferenceNumberService
    private val tenantId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        counters = mockk()
        tenants = mockk()
        service = ReferenceNumberService(counters, tenants)
        coEvery { tenants.findById(tenantId) } returns
            Tenant(id = tenantId, name = "Farmerxential", slug = "farmerxential-org", code = "FX")
    }

    @Test
    fun `formats a farmer number as CODE-FRM-6digit`() = runTest {
        coEvery { counters.allocateNext(tenantId, "FARMER") } returns 123
        assertEquals("FX-FRM-000123", service.generate(tenantId, listOf("FARMER")))
    }

    @Test
    fun `formats a staff number as CODE-STF-6digit`() = runTest {
        coEvery { counters.allocateNext(tenantId, "STAFF") } returns 45
        assertEquals("FX-STF-000045", service.generate(tenantId, listOf("EXTENSION_WORKER")))
    }

    @Test
    fun `guest-only user gets no number and allocates nothing`() = runTest {
        assertNull(service.generate(tenantId, listOf("GUEST")))
    }

    @Test
    fun `sequence beyond 6 digits is not truncated`() = runTest {
        coEvery { counters.allocateNext(tenantId, "FARMER") } returns 1234567
        assertEquals("FX-FRM-1234567", service.generate(tenantId, listOf("FARMER")))
    }
}

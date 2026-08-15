package com.farmerxential.agri.dashboard

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.dashboard.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.dashboard.domain.usecase.DashboardService
import com.farmerxential.agri.modules.dashboard.domain.usecase.DashboardServiceImpl
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class DashboardServiceTest {

    private lateinit var interventionRepository: InterventionRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var dashboardService: DashboardService

    @BeforeEach
    fun setUp() {
        interventionRepository = mockk()
        tenantResolver = mockk()
        dashboardService = DashboardServiceImpl(interventionRepository, tenantResolver)
    }

    @Test
    fun `createIntervention resolves tenant and saves the intervention`() = runTest {
        val tenantId = "adamawa-tenant"
        val tenantUuid = UUID.randomUUID()
        val request = CreateInterventionRequest(title = "Field visit", type = "pest_control")

        coEvery { tenantResolver.resolve(tenantId) } returns tenantUuid
        coEvery { interventionRepository.save(any()) } answers { firstArg() }

        val result = dashboardService.createIntervention(tenantId, request)

        assertEquals("Field visit", result.title)
        assertEquals(tenantUuid, result.tenantId)
        coVerify(exactly = 1) { interventionRepository.save(any()) }
    }

    @Test
    fun `createIntervention throws when tenant cannot be resolved`() = runTest {
        val tenantId = "unknown-tenant"
        val request = CreateInterventionRequest(title = "Field visit", type = "pest_control")
        coEvery { tenantResolver.resolve(tenantId) } returns null

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { dashboardService.createIntervention(tenantId, request) }
        }
    }
}

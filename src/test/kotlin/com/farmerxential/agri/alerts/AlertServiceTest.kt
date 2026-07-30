package com.farmerxential.agri.alerts

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.farmerxential.agri.modules.alerts.domain.port.AlertRepositoryPort
import com.farmerxential.agri.modules.alerts.domain.usecase.AlertService
import com.farmerxential.agri.modules.alerts.domain.usecase.impl.AlertServiceImpl
import com.farmerxential.agri.modules.alerts.dto.CreateAlertRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDateTime
import java.util.UUID

class AlertServiceTest {

    private val alertRepository: AlertRepositoryPort = mockk()
    private val tenantResolver: TenantResolver = mockk()
    private lateinit var service: AlertService

    private val tenantIdStr = "green-farmers-cooperative"
    private val tenantUuid = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        service = AlertServiceImpl(alertRepository, tenantResolver)
        coEvery { tenantResolver.resolve(tenantIdStr) } returns tenantUuid
    }

    @Test
    fun `getActiveAlerts returns flow of active alerts`() = runTest {
        val sampleAlert = createSampleAlert()
        coEvery { alertRepository.findActiveForTenant(tenantUuid) } returns flowOf(sampleAlert)

        val result = service.getActiveAlerts(tenantIdStr).toList()

        assertEquals(1, result.size)
        assertEquals("Fall Armyworm Outbreak", result[0].title)
        coVerify { alertRepository.findActiveForTenant(tenantUuid) }
    }

    @Test
    fun `getAlertById returns alert when found`() = runTest {
        val alertId = UUID.randomUUID()
        val sampleAlert = createSampleAlert(id = alertId)
        coEvery { alertRepository.findByIdAndTenantId(alertId, tenantUuid) } returns sampleAlert

        val result = service.getAlertById(tenantIdStr, alertId)

        assertEquals(alertId, result.id)
        assertEquals("high", result.level)
    }

    @Test
    fun `getAlertById throws exception when not found`() = runTest {
        val alertId = UUID.randomUUID()
        coEvery { alertRepository.findByIdAndTenantId(alertId, tenantUuid) } returns null

        assertThrows(ResponseStatusException::class.java) {
            kotlinx.coroutines.runBlocking { service.getAlertById(tenantIdStr, alertId) }
        }
    }

    @Test
    fun `createAlert saves and returns created alert`() = runTest {
        val request = CreateAlertRequest(
            level = "critical",
            type = "pest_control",
            title = "Locust Threat",
            description = "Locust swarms reported",
            affectedFarmers = 45,
            affectedHectares = 120.0
        )
        val createdAlert = createSampleAlert(title = "Locust Threat", level = "critical")
        coEvery { alertRepository.save(tenantUuid, any()) } returns createdAlert

        val result = service.createAlert(tenantIdStr, request)

        assertEquals("Locust Threat", result.title)
        assertEquals("critical", result.level)
        coVerify { alertRepository.save(tenantUuid, any()) }
    }

    @Test
    fun `updateAlertStatus updates status successfully`() = runTest {
        val alertId = UUID.randomUUID()
        val updatedAlert = createSampleAlert(id = alertId, status = "resolved")
        coEvery { alertRepository.updateStatus(alertId, tenantUuid, "resolved") } returns updatedAlert

        val result = service.updateAlertStatus(tenantIdStr, alertId, "resolved")

        assertEquals("resolved", result.status)
    }

    @Test
    fun `deleteAlert returns true when alert deleted`() = runTest {
        val alertId = UUID.randomUUID()
        coEvery { alertRepository.delete(alertId, tenantUuid) } returns true

        val result = service.deleteAlert(tenantIdStr, alertId)

        assertTrue(result)
        coVerify { alertRepository.delete(alertId, tenantUuid) }
    }

    private fun createSampleAlert(
        id: UUID = UUID.randomUUID(),
        title: String = "Fall Armyworm Outbreak",
        level: String = "high",
        status: String = "active"
    ) = Alert(
        id = id,
        regionId = UUID.randomUUID(),
        regionName = "Adamawa State",
        level = level,
        type = "pest_control",
        title = title,
        description = "NDVI reduction",
        affectedFarmers = 120,
        affectedHectares = 340.5,
        crop = "maize",
        issuedAt = LocalDateTime.now(),
        expiresAt = LocalDateTime.now().plusDays(7),
        status = status,
        assignedTo = null,
        riskScore = 78.0
    )
}

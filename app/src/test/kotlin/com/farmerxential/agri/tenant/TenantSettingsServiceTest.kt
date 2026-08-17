package com.farmerxential.agri.tenant

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantSettingsRequest
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantSettingsService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantSettingsServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

/** Moved out of DashboardServiceTest — settings moved from DashboardService to TenantSettingsService (see AdminTenantController split). */
class TenantSettingsServiceTest {

    private lateinit var tenantSettingsRepository: TenantSettingsRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var tenantSettingsService: TenantSettingsService

    @BeforeEach
    fun setUp() {
        tenantSettingsRepository = mockk()
        tenantResolver = mockk()
        tenantSettingsService = TenantSettingsServiceImpl(tenantSettingsRepository, tenantResolver)
    }

    @Test
    fun `getSettings creates default settings if tenant settings do not exist`() = runTest {
        val tenantId = "adamawa-tenant"
        val tenantUuid = UUID.randomUUID()
        val defaultEntity = TenantSettings(tenantId = tenantUuid)

        coEvery { tenantResolver.resolve(tenantId) } returns tenantUuid
        coEvery { tenantSettingsRepository.findByTenantId(tenantUuid) } returns null
        coEvery { tenantSettingsRepository.save(any()) } returns defaultEntity

        val result = tenantSettingsService.getSettings(tenantId)

        assertNotNull(result)
        assertEquals("Acme AgriTech Corp", result.organizationName)

        coVerify(exactly = 1) { tenantSettingsRepository.save(any()) }
    }

    @Test
    fun `updateSettings updates organization name and returns updated entity`() = runTest {
        val tenantId = "kaduna-tenant"
        val tenantUuid = UUID.randomUUID()
        val existingEntity = TenantSettings(tenantId = tenantUuid, organizationName = "Old Name")
        val updatedEntity = existingEntity.copy(organizationName = "Kaduna Grain Corp")

        coEvery { tenantResolver.resolve(tenantId) } returns tenantUuid
        coEvery { tenantSettingsRepository.findByTenantId(tenantUuid) } returns existingEntity
        coEvery { tenantSettingsRepository.save(any()) } returns updatedEntity

        val result = tenantSettingsService.updateSettings(
            tenantId,
            UpdateTenantSettingsRequest(organizationName = "Kaduna Grain Corp")
        )

        assertNotNull(result)
        assertEquals("Kaduna Grain Corp", result.organizationName)

        coVerify(exactly = 1) { tenantSettingsRepository.save(any()) }
    }

    @Test
    fun `updateSettings persists ALL editable fields, not just the original five`() = runTest {
        // Regression guard: the request DTO + service used to map only organizationName/supportEmail/
        // minRiskScore/smsAlertsEnabled/require2Fa, silently dropping everything else. This asserts
        // the full set now round-trips onto the saved entity.
        val tenantId = "kano-tenant"
        val tenantUuid = UUID.randomUUID()
        val existing = TenantSettings(tenantId = tenantUuid)
        val saved = slot<TenantSettings>()

        coEvery { tenantResolver.resolve(tenantId) } returns tenantUuid
        coEvery { tenantSettingsRepository.findByTenantId(tenantUuid) } returns existing
        coEvery { tenantSettingsRepository.save(capture(saved)) } answers { saved.captured }

        tenantSettingsService.updateSettings(
            tenantId,
            UpdateTenantSettingsRequest(
                timezone = "Africa/Nairobi (UTC+03:00)",
                ndviDroughtThreshold = 0.42,
                rainfallDeficitThreshold = 12.5,
                pestPressureAlertLevel = 80.0,
                autoEscalateAfterHrs = 12,
                emailDigestEnabled = false,
                criticalPushEnabled = true,
                weeklyReportEnabled = false,
                ccAlertEmails = "ops@x.com",
                sessionTimeoutMins = 45,
                auditLoggingEnabled = true,
                primarySatelliteProvider = "Landsat-9 (USGS)",
                icpacWeatherApiEnabled = false,
                iotSensorNetworkEnabled = true,
                koboCollectWebhookEnabled = true,
                autoApproveFarmers = true,
                highRiskThreshold = 55
            )
        )

        val e = saved.captured
        assertEquals("Africa/Nairobi (UTC+03:00)", e.timezone)
        assertEquals(0.42, e.ndviDroughtThreshold)
        assertEquals(12.5, e.rainfallDeficitThreshold)
        assertEquals(80.0, e.pestPressureAlertLevel)
        assertEquals(12, e.autoEscalateAfterHrs)
        assertFalse(e.emailDigestEnabled)
        assertTrue(e.criticalPushEnabled)
        assertFalse(e.weeklyReportEnabled)
        assertEquals("ops@x.com", e.ccAlertEmails)
        assertEquals(45, e.sessionTimeoutMins)
        assertTrue(e.auditLoggingEnabled)
        assertEquals("Landsat-9 (USGS)", e.primarySatelliteProvider)
        assertFalse(e.icpacWeatherApiEnabled)
        assertTrue(e.iotSensorNetworkEnabled)
        assertTrue(e.koboCollectWebhookEnabled)
        assertTrue(e.autoApproveFarmers)
        assertEquals(55, e.highRiskThreshold)
    }

    @Test
    fun `updateSettings leaves unspecified fields unchanged (partial update)`() = runTest {
        val tenantId = "borno-tenant"
        val tenantUuid = UUID.randomUUID()
        val existing = TenantSettings(tenantId = tenantUuid, timezone = "Africa/Lagos (UTC+01:00)", minRiskScore = 60)
        val saved = slot<TenantSettings>()

        coEvery { tenantResolver.resolve(tenantId) } returns tenantUuid
        coEvery { tenantSettingsRepository.findByTenantId(tenantUuid) } returns existing
        coEvery { tenantSettingsRepository.save(capture(saved)) } answers { saved.captured }

        tenantSettingsService.updateSettings(tenantId, UpdateTenantSettingsRequest(minRiskScore = 75))

        assertEquals(75, saved.captured.minRiskScore)                        // changed
        assertEquals("Africa/Lagos (UTC+01:00)", saved.captured.timezone)    // untouched
    }

    @Test
    fun `getSettings throws when tenant cannot be resolved`() = runTest {
        val tenantId = "unknown-tenant"
        coEvery { tenantResolver.resolve(tenantId) } returns null

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { tenantSettingsService.getSettings(tenantId) }
        }
    }
}

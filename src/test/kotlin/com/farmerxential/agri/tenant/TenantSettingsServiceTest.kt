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
    fun `getSettings throws when tenant cannot be resolved`() = runTest {
        val tenantId = "unknown-tenant"
        coEvery { tenantResolver.resolve(tenantId) } returns null

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { tenantSettingsService.getSettings(tenantId) }
        }
    }
}

package com.farmerxential.agri.dashboard

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.contracts.farmer.FarmerStatsReader
import com.farmerxential.agri.contracts.identity.UserBrief
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.regions.RegionBrief
import com.farmerxential.agri.contracts.regions.RegionDirectory
import com.farmerxential.agri.contracts.specialties.SpecialtyDirectory
import com.farmerxential.agri.contracts.workers.ExtensionWorkerBrief
import com.farmerxential.agri.contracts.workers.ExtensionWorkerDirectory
import com.farmerxential.agri.modules.dashboard.domain.usecase.AdminDashboardExtensionWorkersReportUseCase
import com.farmerxential.agri.testsupport.PassthroughCacheService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.UUID

/**
 * The report used to publish `extension_worker_profiles.active_cases`, a column written only by an
 * admin typing into a form — so it read 0 for everyone and the caseload chart drew a flat floor.
 * `farmersRegistered` is a real count, and these pin the two things a count has to get right:
 * attributing it to the right worker, and still reporting the workers who have none.
 */
class ExtensionWorkersReportCountTest {

    private lateinit var workers: ExtensionWorkerDirectory
    private lateinit var specialties: SpecialtyDirectory
    private lateinit var users: UserDirectory
    private lateinit var farmerStats: FarmerStatsReader
    private lateinit var regions: RegionDirectory
    private lateinit var tenantResolver: TenantResolver
    private lateinit var useCase: AdminDashboardExtensionWorkersReportUseCase

    private val tenant = UUID.randomUUID()
    private val regionId = UUID.randomUUID()

    private val busyUserId = UUID.randomUUID()
    private val idleUserId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        workers = mockk()
        specialties = mockk()
        users = mockk()
        farmerStats = mockk()
        regions = mockk()
        tenantResolver = mockk()
        useCase = AdminDashboardExtensionWorkersReportUseCase(
            workers, specialties, users, farmerStats, regions, tenantResolver,
            TenantScopedCache(PassthroughCacheService()), CacheProperties(),
        )

        coEvery { tenantResolver.resolve(any()) } returns tenant
        coEvery { workers.findAllByTenantId(tenant) } returns listOf(worker(busyUserId), worker(idleUserId))
        coEvery { workers.findSpecialtyIdsForWorker(any()) } returns emptyList()
        coEvery { users.findAllById(any()) } returns listOf(person(busyUserId), person(idleUserId))
        every { regions.findAllById(any()) } returns flowOf(
            RegionBrief(regionId, "Kano", BigDecimal.ONE, BigDecimal.ONE)
        )
    }

    private fun worker(userId: UUID) = ExtensionWorkerBrief(
        id = UUID.randomUUID(),
        userId = userId,
        regionId = regionId,
        // Deliberately non-zero: if the report ever reads this again the tests below fail.
        activeCases = 99,
    )

    private fun person(id: UUID) = UserBrief(
        id = id,
        firstName = "Jim",
        lastName = "Consider",
        email = null,
        phone = "08000000000",
    )

    @Test
    fun `counts the farmers each worker registered`() = runTest {
        coEvery { farmerStats.countFarmersByCreator(tenant) } returns mapOf(busyUserId to 3L)

        val report = useCase.execute(tenant.toString())

        assertEquals(3, report.single { it.userId == busyUserId.toString() }.farmersRegistered)
    }

    @Test
    fun `a worker who registered nobody still appears, as zero`() = runTest {
        coEvery { farmerStats.countFarmersByCreator(tenant) } returns mapOf(busyUserId to 3L)

        val report = useCase.execute(tenant.toString())

        assertEquals(2, report.size)
        assertEquals(0, report.single { it.userId == idleUserId.toString() }.farmersRegistered)
    }

    /** The stored column is 99 on both workers; nothing may read it. */
    @Test
    fun `the hand-entered activeCases column is not what gets published`() = runTest {
        coEvery { farmerStats.countFarmersByCreator(tenant) } returns emptyMap()

        val report = useCase.execute(tenant.toString())

        assertEquals(listOf(0, 0), report.map { it.farmersRegistered })
    }
}

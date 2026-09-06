package com.farmerxential.agri.dashboard

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.dashboard.domain.usecase.AdminDashboardExtensionWorkersReportUseCase
import com.farmerxential.agri.modules.regions.domain.model.Region
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.testsupport.PassthroughCacheService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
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

    private lateinit var workers: ExtensionWorkerRepositoryPort
    private lateinit var specialties: SpecialtyRepositoryPort
    private lateinit var users: UserRepositoryPort
    private lateinit var regions: RegionRepositoryPort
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
        regions = mockk()
        tenantResolver = mockk()
        useCase = AdminDashboardExtensionWorkersReportUseCase(
            workers, specialties, users, regions, tenantResolver,
            TenantScopedCache(PassthroughCacheService()), CacheProperties(),
        )

        coEvery { tenantResolver.resolve(any()) } returns tenant
        every { workers.findAllByTenantId(tenant) } returns flowOf(
            worker(busyUserId), worker(idleUserId),
        )
        every { workers.findSpecialtyIdsForWorker(any()) } returns emptyFlow()
        every { users.findAllById(any()) } returns flowOf(person(busyUserId), person(idleUserId))
        every { regions.findAllById(any()) } returns flowOf(
            Region(regionId, "Kano", "North", BigDecimal.ONE, BigDecimal.ONE, 1, 1)
        )
    }

    private fun worker(userId: UUID) = ExtensionWorker(
        id = UUID.randomUUID(),
        userId = userId,
        tenantId = tenant,
        regionId = regionId,
        // Deliberately non-zero: if the report ever reads this again the tests below fail.
        activeCases = 99,
    )

    private fun person(id: UUID) = User(
        id = id,
        tenantId = tenant,
        firstName = "Jim",
        lastName = "Consider",
        phone = "08000000000",
        passwordHash = "x",
    )

    @Test
    fun `counts the farmers each worker registered`() = runTest {
        coEvery { users.countFarmersByCreator(tenant) } returns mapOf(busyUserId to 3L)

        val report = useCase.execute(tenant.toString())

        assertEquals(3, report.single { it.userId == busyUserId.toString() }.farmersRegistered)
    }

    @Test
    fun `a worker who registered nobody still appears, as zero`() = runTest {
        coEvery { users.countFarmersByCreator(tenant) } returns mapOf(busyUserId to 3L)

        val report = useCase.execute(tenant.toString())

        assertEquals(2, report.size)
        assertEquals(0, report.single { it.userId == idleUserId.toString() }.farmersRegistered)
    }

    /** The stored column is 99 on both workers; nothing may read it. */
    @Test
    fun `the hand-entered activeCases column is not what gets published`() = runTest {
        coEvery { users.countFarmersByCreator(tenant) } returns emptyMap()

        val report = useCase.execute(tenant.toString())

        assertEquals(listOf(0, 0), report.map { it.farmersRegistered })
    }
}

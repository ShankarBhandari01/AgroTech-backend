package com.farmerxential.agri.interventions

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.interventions.domain.InterventionCaches
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import com.farmerxential.agri.modules.interventions.domain.usecase.InterventionService
import com.farmerxential.agri.modules.interventions.domain.usecase.impl.InterventionServiceImpl
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.util.UUID

class InterventionServiceTest {

    private lateinit var repository: InterventionRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var cache: TenantScopedCache
    private lateinit var auditRecorder: AuditRecorder
    private lateinit var service: InterventionService

    private val tenantId = UUID.randomUUID()
    private val interventionId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        repository = mockk()
        tenantResolver = mockk()
        cache = mockk(relaxed = true)
        auditRecorder = mockk(relaxed = true)
        service = InterventionServiceImpl(repository, tenantResolver, cache, auditRecorder)
        coEvery { tenantResolver.resolve("acme") } returns tenantId
        coEvery { tenantResolver.resolve("nobody") } returns null
    }

    private fun existing(status: InterventionStatus) = Intervention(
        id = interventionId,
        tenantId = tenantId,
        title = "Field visit",
        type = "pest_control",
        status = status
    )

    private fun stubSave() = slot<Intervention>().also { captured ->
        coEvery { repository.save(capture(captured)) } answers { captured.captured }
    }

    // ------------------------------------------------------------------ create

    @Test
    fun `create resolves the tenant and stamps it on the row`() = runTest {
        val saved = stubSave()

        val result = service.create("acme", CreateInterventionRequest(title = "Field visit", type = "pest_control"))

        assertEquals(tenantId, saved.captured.tenantId)
        assertEquals(InterventionStatus.PENDING, result.status)
        // Existing behaviour, kept: an intervention with no date lands on today rather than in the
        // unscheduled bucket at the bottom of the list.
        assertEquals(LocalDate.now(), result.scheduledDate)
    }

    @Test
    fun `create rejects a tenant that cannot be resolved`() = runTest {
        val error = assertThrows<ResponseStatusException> {
            service.create("nobody", CreateInterventionRequest(title = "Field visit", type = "pest_control"))
        }
        assertEquals(HttpStatus.BAD_REQUEST, error.statusCode)
    }

    @Test
    fun `create honours an explicit status so a past visit can be logged as done`() = runTest {
        stubSave()

        val result = service.create(
            "acme",
            CreateInterventionRequest(title = "Visited last week", type = "irrigation", status = InterventionStatus.COMPLETED)
        )

        assertEquals(InterventionStatus.COMPLETED, result.status)
    }

    // ------------------------------------------------------------------ cache eviction

    /**
     * The dashboard serves its intervention list from a cache with a TTL of minutes. Without an
     * eviction on write, somebody who logs an intervention is shown the list from before they did —
     * which reads as the work having been lost, and is the failure the cache would otherwise
     * introduce. Asserted per mutating path rather than once, because the risk is a NEW mutation
     * being added that writes through the repository directly and silently skips the eviction.
     */
    @Test
    fun `create evicts the dashboard intervention list`() = runTest {
        stubSave()

        service.create("acme", CreateInterventionRequest(title = "Field visit", type = "pest_control"))

        coVerify(exactly = 1) {
            cache.evict(InterventionCaches.DASHBOARD_LIST, InterventionCaches.DASHBOARD_LIST_KEY)
        }
    }

    @Test
    fun `update evicts the dashboard intervention list`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.PENDING)
        stubSave()

        service.update("acme", interventionId, UpdateInterventionRequest(title = "Renamed"))

        coVerify(exactly = 1) {
            cache.evict(InterventionCaches.DASHBOARD_LIST, InterventionCaches.DASHBOARD_LIST_KEY)
        }
    }

    @Test
    fun `a status change evicts the dashboard intervention list`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.PENDING)
        stubSave()

        service.changeStatus("acme", interventionId, InterventionStatus.IN_PROGRESS, null)

        coVerify(exactly = 1) {
            cache.evict(InterventionCaches.DASHBOARD_LIST, InterventionCaches.DASHBOARD_LIST_KEY)
        }
    }

    @Test
    fun `assigning a worker evicts the dashboard intervention list`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.PENDING)
        stubSave()

        service.assign("acme", interventionId, UUID.randomUUID())

        coVerify(exactly = 1) {
            cache.evict(InterventionCaches.DASHBOARD_LIST, InterventionCaches.DASHBOARD_LIST_KEY)
        }
    }

    /**
     * A refused write must not evict. Dropping the entry anyway would be harmless to correctness but
     * would let a client empty the cache on demand by spamming transitions the service rejects.
     */
    @Test
    fun `a refused transition evicts nothing`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.COMPLETED)

        assertThrows<ResponseStatusException> {
            service.changeStatus("acme", interventionId, InterventionStatus.PENDING, null)
        }

        coVerify(exactly = 0) { cache.evict(any(), any()) }
    }

    // ------------------------------------------------------------------ status

    @Test
    fun `a legal transition is saved`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.PENDING)
        val saved = stubSave()

        val result = service.changeStatus("acme", interventionId, InterventionStatus.IN_PROGRESS, null)

        assertEquals(InterventionStatus.IN_PROGRESS, result.status)
        assertEquals(InterventionStatus.IN_PROGRESS, saved.captured.status)
    }

    @Test
    fun `an illegal transition is refused with 409 and never reaches the repository`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.COMPLETED)

        val error = assertThrows<ResponseStatusException> {
            service.changeStatus("acme", interventionId, InterventionStatus.PENDING, null)
        }

        assertEquals(HttpStatus.CONFLICT, error.statusCode)
        // repository.save is not stubbed, so any call would fail the test on its own.
    }

    @Test
    fun `skipping in_progress is refused`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.PENDING)

        val error = assertThrows<ResponseStatusException> {
            service.changeStatus("acme", interventionId, InterventionStatus.COMPLETED, null)
        }

        assertEquals(HttpStatus.CONFLICT, error.statusCode)
    }

    @Test
    fun `re-sending the same status is a no-op, not an error`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.IN_PROGRESS)

        val result = service.changeStatus("acme", interventionId, InterventionStatus.IN_PROGRESS, null)

        assertEquals(InterventionStatus.IN_PROGRESS, result.status)
    }

    @Test
    fun `completing records the outcome`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.IN_PROGRESS)
        val saved = stubSave()

        service.changeStatus("acme", interventionId, InterventionStatus.COMPLETED, "Sprayed 4 ha")

        assertEquals("Sprayed 4 ha", saved.captured.outcome)
    }

    @Test
    fun `a missing intervention is 404`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns null

        val error = assertThrows<ResponseStatusException> {
            service.changeStatus("acme", interventionId, InterventionStatus.IN_PROGRESS, null)
        }

        assertEquals(HttpStatus.NOT_FOUND, error.statusCode)
    }

    // ------------------------------------------------------------------ update & assign

    @Test
    fun `update leaves unsupplied fields alone`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns
            existing(InterventionStatus.PENDING).copy(notes = "original", type = "pest_control")
        val saved = stubSave()

        service.update("acme", interventionId, UpdateInterventionRequest(title = "Renamed"))

        assertEquals("Renamed", saved.captured.title)
        assertEquals("original", saved.captured.notes)
        assertEquals("pest_control", saved.captured.type)
    }

    @Test
    fun `a completed intervention can no longer be edited or reassigned`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns existing(InterventionStatus.COMPLETED)

        assertEquals(
            HttpStatus.CONFLICT,
            assertThrows<ResponseStatusException> {
                service.update("acme", interventionId, UpdateInterventionRequest(title = "Renamed"))
            }.statusCode
        )
        assertEquals(
            HttpStatus.CONFLICT,
            assertThrows<ResponseStatusException> {
                service.assign("acme", interventionId, UUID.randomUUID())
            }.statusCode
        )
    }

    @Test
    fun `assigning with a null worker unassigns`() = runTest {
        coEvery { repository.findById(interventionId, tenantId) } returns
            existing(InterventionStatus.PENDING).copy(extensionWorkerId = UUID.randomUUID())
        val saved = stubSave()

        service.assign("acme", interventionId, null)

        assertNull(saved.captured.extensionWorkerId)
    }

    // ------------------------------------------------------------------ paging

    @Test
    fun `list clamps the page size and turns page into an offset`() = runTest {
        val filters = InterventionFilters(status = InterventionStatus.PENDING)
        every { repository.findPage(tenantId, filters, 200, 400) } returns flowOf(existing(InterventionStatus.PENDING))
        coEvery { repository.count(tenantId, filters) } returns 1

        // limit 5000 is clamped to 200, and page 3 of 200 starts at offset 400.
        val result = service.list("acme", filters, page = 3, limit = 5000)

        assertEquals(200, result.limit)
        assertEquals(3, result.page)
        assertEquals(1, result.total)
        assertEquals(1, result.data.size)
    }

    @Test
    fun `a page below one is treated as the first page`() = runTest {
        val filters = InterventionFilters()
        every { repository.findPage(tenantId, filters, 20, 0) } returns flowOf()
        coEvery { repository.count(tenantId, filters) } returns 0

        val result = service.list("acme", filters, page = 0, limit = 20)

        assertEquals(1, result.page)
    }
}

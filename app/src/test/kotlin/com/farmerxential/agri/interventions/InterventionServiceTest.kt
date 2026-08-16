package com.farmerxential.agri.interventions

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import com.farmerxential.agri.modules.interventions.domain.usecase.InterventionService
import com.farmerxential.agri.modules.interventions.domain.usecase.impl.InterventionServiceImpl
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionRequest
import io.mockk.coEvery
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
    private lateinit var service: InterventionService

    private val tenantId = UUID.randomUUID()
    private val interventionId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        repository = mockk()
        tenantResolver = mockk()
        service = InterventionServiceImpl(repository, tenantResolver)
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

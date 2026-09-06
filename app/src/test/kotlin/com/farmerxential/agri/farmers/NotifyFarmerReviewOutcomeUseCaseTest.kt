package com.farmerxential.agri.farmers

import com.farmerxential.agri.core.notifications.FarmerReviewDecided
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.core.notifications.NotificationEvent
import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.usecase.NotifyFarmerReviewOutcomeUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.UUID

class NotifyFarmerReviewOutcomeUseCaseTest {

    private val farmerId = UUID.randomUUID()
    private val tenantId = UUID.randomUUID()
    private val workerId = UUID.randomUUID()

    private fun submission(status: String, submittedBy: UUID? = workerId) = FarmerReviewRequest(
        id = UUID.randomUUID(),
        farmerId = farmerId, tenantId = tenantId, farmerName = "Ada Obi",
        submittedBy = submittedBy, status = status, rejectionReason = "NIN does not match",
        reviewedBy = null, reviewedAt = null,
        createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z"),
        updatedAt = OffsetDateTime.parse("2026-01-02T00:00:00Z")
    )

    private fun useCase(
        submission: FarmerReviewRequest?,
        dispatcher: NotificationDispatcher
    ): NotifyFarmerReviewOutcomeUseCase {
        val port: FarmerReviewRepositoryPort = mockk()
        coEvery { port.findLatestByFarmer(farmerId) } returns submission
        return NotifyFarmerReviewOutcomeUseCase(port, dispatcher)
    }

    @Test
    fun `a decision reaches the worker who submitted the farmer`() = runTest {
        val dispatcher: NotificationDispatcher = mockk(relaxed = true)
        val sent = slot<NotificationEvent>()
        coEvery { dispatcher.dispatch(capture(sent)) } returns Unit

        useCase(submission("REJECTED"), dispatcher).execute(farmerId)

        val event = sent.captured as FarmerReviewDecided
        assertEquals(workerId, event.workerId)
        assertEquals(workerId, event.audienceUserId)
        assertEquals(farmerId, event.farmerId)
        assertEquals("NIN does not match", event.reason)
    }

    @Test
    fun `a farmer put back in the queue is not a decision and notifies nobody`() = runTest {
        // NOT relaxed: any dispatch fails the test.
        val dispatcher: NotificationDispatcher = mockk()

        useCase(submission("PENDING"), dispatcher).execute(farmerId)

        coVerify(exactly = 0) { dispatcher.dispatch(any()) }
    }

    @Test
    fun `a farmer nobody submitted has nobody waiting on the outcome`() = runTest {
        val dispatcher: NotificationDispatcher = mockk()

        useCase(submission("APPROVED", submittedBy = null), dispatcher).execute(farmerId)

        coVerify(exactly = 0) { dispatcher.dispatch(any()) }
    }

    @Test
    fun `an unknown farmer is a no-op, not a crash`() = runTest {
        val dispatcher: NotificationDispatcher = mockk()

        useCase(null, dispatcher).execute(farmerId)

        coVerify(exactly = 0) { dispatcher.dispatch(any()) }
    }
}

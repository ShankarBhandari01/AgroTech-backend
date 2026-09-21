package com.farmerxential.agri.farmers

import com.farmerxential.agri.modules.users.farmers.domain.model.FarmerReviewRequest
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.usecase.impl.FarmerReviewServiceImpl
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

class FarmerReviewServiceTest {

    private val workerId = UUID.randomUUID()
    private val port: FarmerReviewRepositoryPort = mockk()

    // Relaxed: the photo verdict is an enrichment on top of the page, and these tests are about
    // the page. PhotoAuthenticityUseCaseTest covers what goes into a verdict.
    private val media: com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort =
        mockk(relaxed = true)
    private val service = FarmerReviewServiceImpl(port, media)

    private fun request(status: String) = FarmerReviewRequest(
        id = UUID.randomUUID(), tenantId = UUID.randomUUID(), farmerId = UUID.randomUUID(),
        farmerName = "Ada Obi", submittedBy = workerId, status = status, rejectionReason = null,
        reviewedBy = null, reviewedAt = null,
        createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z"),
        updatedAt = OffsetDateTime.parse("2026-01-01T00:00:00Z")
    )

    @Test
    fun `a lowercase status filter reaches the repository uppercased`() = runTest {
        every { port.findBySubmitter(workerId, "PENDING", 20, 0) } returns flowOf(request("PENDING"))
        coEvery { port.countBySubmitter(workerId, "PENDING") } returns 1

        val page = service.listSubmissions(workerId, status = "pending")

        assertThat(page.total).isEqualTo(1)
        assertThat(page.data).hasSize(1)
    }

    @Test
    fun `no filter asks for every state`() = runTest {
        every { port.findBySubmitter(workerId, null, 20, 0) } returns flowOf(request("APPROVED"))
        coEvery { port.countBySubmitter(workerId, null) } returns 1

        assertThat(service.listSubmissions(workerId).data).hasSize(1)
    }

    @Test
    fun `an unknown status is rejected rather than silently matching nothing`() = runTest {
        // The failure this prevents: ?status=APROVED returning an empty page, which a worker reads
        // as "I have submitted nobody" rather than "you typed it wrong".
        val error = runCatching { service.listSubmissions(workerId, status = "APROVED") }.exceptionOrNull()

        assertThat(error)
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("Unknown status")
    }
}

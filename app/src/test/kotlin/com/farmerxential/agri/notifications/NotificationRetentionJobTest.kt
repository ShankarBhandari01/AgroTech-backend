package com.farmerxential.agri.notifications

import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationRetentionJob
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

class NotificationRetentionJobTest {

    private val repository: NotificationRepositoryPort = mockk()

    @Test
    fun `purges at the ninety day boundary and no earlier`() {
        val cutoff = slot<OffsetDateTime>()
        coEvery { repository.purgeOlderThan(capture(cutoff)) } returns 4

        NotificationRetentionJob(repository).purge()

        val daysBack = ChronoUnit.DAYS.between(cutoff.captured, OffsetDateTime.now())
        assertTrue(daysBack in 89..90, "cutoff should be ~90 days ago, was $daysBack days")
    }
}

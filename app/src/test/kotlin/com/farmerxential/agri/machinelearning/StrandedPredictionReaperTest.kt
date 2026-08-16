package com.farmerxential.agri.machinelearning

import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.usecase.StrandedPredictionReaper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * A prediction row is written `queued` and moved to `running`, and nothing reconciles either. A
 * lost queue job or a consumer that dies mid-run leaves the row non-terminal for ever, which the
 * dashboard renders as a spinner with no end — six such rows existed when this was written, the
 * oldest 22 days old.
 */
class StrandedPredictionReaperTest {

    private val predictions: FarmerPredictionRepositoryPort = mockk()

    private fun reaper(minutes: Long = 15) = StrandedPredictionReaper(predictions, minutes)

    @Test
    fun `the cutoff is far enough back that a live prediction is never reaped`() {
        val cutoff = slot<LocalDateTime>()
        coEvery { predictions.failStranded(capture(cutoff), any()) } returns 0

        reaper().reap()

        // The ML call's own limit is 30 seconds. Fifteen minutes is thirty times that, so a job
        // that is genuinely still working cannot fall behind the cutoff.
        val minutesBack = ChronoUnit.MINUTES.between(cutoff.captured, LocalDateTime.now())
        assertTrue(minutesBack in 14..16, "cutoff should be ~15 minutes back, was $minutesBack")
    }

    @Test
    fun `the row is told why it stopped, not merely that it did`() {
        val reason = slot<String>()
        coEvery { predictions.failStranded(any(), capture(reason)) } returns 3

        reaper().reap()

        // error_message is what the UI and a support conversation have to work from; "failed" with
        // no reason is barely better than the spinner it replaces.
        assertTrue(reason.captured.isNotBlank())
        assertTrue(
            reason.captured.contains("Abandoned", ignoreCase = true),
            "the reason should say it was abandoned, not imply the model rejected it: '${reason.captured}'"
        )
    }

    @Test
    fun `a sweep failure is logged, never thrown`() {
        // @Scheduled runs this on a shared scheduler thread — five other jobs are on it. An escaping
        // exception there is not this job's problem alone.
        coEvery { predictions.failStranded(any(), any()) } throws IllegalStateException("connection lost")

        reaper().reap()   // must not throw

        coVerify { predictions.failStranded(any(), any()) }
    }

    @Test
    fun `a configured threshold is honoured, so it can be tightened without a rebuild`() {
        val cutoff = slot<LocalDateTime>()
        coEvery { predictions.failStranded(capture(cutoff), any()) } returns 0

        reaper(minutes = 60).reap()

        val minutesBack = ChronoUnit.MINUTES.between(cutoff.captured, LocalDateTime.now())
        assertTrue(minutesBack in 59..61, "expected the configured 60 minutes, was $minutesBack")
    }
}

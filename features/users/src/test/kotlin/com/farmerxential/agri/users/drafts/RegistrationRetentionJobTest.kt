package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.drafts.scheduled.RegistrationRetentionJob
import com.farmerxential.agri.modules.users.idempotency.domain.port.IdempotencyKeyRepositoryPort
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.jupiter.api.Test

class RegistrationRetentionJobTest {

    private val drafts: RegistrationDraftRepositoryPort = mockk()
    private val keys: IdempotencyKeyRepositoryPort = mockk()
    private val job = RegistrationRetentionJob(drafts, keys)

    @Test
    fun `the purge clears both tables`() {
        coEvery { drafts.purgeExpired() } returns 4L
        coEvery { keys.purgeExpired() } returns 11L

        job.purge()

        coVerify(exactly = 1) { drafts.purgeExpired() }
        coVerify(exactly = 1) { keys.purgeExpired() }
    }

    /**
     * An exception escaping a `@Scheduled` method kills the schedule silently — nothing logs, and the
     * only symptom is a table that stops shrinking, months later.
     */
    @Test
    fun `a failing purge is logged, never thrown into the scheduler`() {
        coEvery { drafts.purgeExpired() } throws IllegalStateException("connection reset")
        coEvery { keys.purgeExpired() } returns 0L

        job.purge()
    }

    /**
     * The two deletes are independent. Idempotency keys must still be reclaimed on a night when the
     * drafts table is the thing having trouble.
     */
    @Test
    fun `one table failing does not stop the other`() {
        coEvery { drafts.purgeExpired() } throws IllegalStateException("deadlock detected")
        coEvery { keys.purgeExpired() } returns 3L

        job.purge()

        coVerify(exactly = 1) { keys.purgeExpired() }
    }
}

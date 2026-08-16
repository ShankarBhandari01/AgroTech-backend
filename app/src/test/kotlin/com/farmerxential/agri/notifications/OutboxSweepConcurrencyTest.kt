package com.farmerxential.agri.notifications

import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxEntity
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxR2dbcRepository
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxService
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxSweeper
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * The sweep sends concurrently, bounded.
 *
 * It is safe to do so because `claim` is an atomic compare-and-set — `UPDATE ... WHERE id = ? AND
 * status = 'PENDING'`, returning the affected count — so exactly one worker can ever win a row,
 * on this instance or another. That property was always there; the sweep simply left it unused and
 * sent one row at a time.
 *
 * The bound is the point. The R2DBC pool has 50 connections and every HTTP request draws from the
 * same one, so a background job nobody is waiting on must never be able to starve the request path.
 */
class OutboxSweepConcurrencyTest {

    private val repository: NotificationOutboxR2dbcRepository = mockk(relaxed = true)
    private val outboxService: NotificationOutboxService = mockk()

    private fun row() = NotificationOutboxEntity(
        id = UUID.randomUUID(), tenantId = UUID.randomUUID(), eventType = "UserInvited",
        channel = "EMAIL", body = "b", dedupeKey = UUID.randomUUID().toString()
    )

    private fun sweeperOver(rows: List<NotificationOutboxEntity>): NotificationOutboxSweeper {
        coEvery { repository.reclaimStuck(any()) } returns 0
        coEvery { repository.findDue(any()) } returns rows.asFlow()
        return NotificationOutboxSweeper(repository, outboxService, enabled = true)
    }

    @Test
    fun `every due row is attempted exactly once`() {
        val rows = List(30) { row() }
        val attempts = AtomicInteger()
        coEvery { outboxService.attempt(any()) } coAnswers { attempts.incrementAndGet(); true }

        sweeperOver(rows).sweep()

        // Concurrency must not drop or duplicate work — the row set is the contract.
        assertEquals(30, attempts.get())
    }

    @Test
    fun `no more than the configured number of sends run at once`() {
        val rows = List(40) { row() }
        val inFlight = AtomicInteger()
        val peak = AtomicInteger()
        coEvery { outboxService.attempt(any()) } coAnswers {
            val now = inFlight.incrementAndGet()
            peak.updateAndGet { seen -> maxOf(seen, now) }
            delay(20)                       // hold the "connection" long enough to overlap
            inFlight.decrementAndGet()
            true
        }

        sweeperOver(rows).sweep()

        // The whole reason the sweep was sequential was the shared 50-connection pool. Unbounded
        // parallelism here would let a background job starve the request path.
        assertTrue(peak.get() > 1, "sends should overlap, otherwise this is still sequential")
        assertTrue(peak.get() <= 8, "peak concurrency was ${peak.get()}, must not exceed the bound")
    }

    @Test
    fun `a row that fails to send does not stop the rest`() {
        val rows = List(10) { row() }
        val attempted = AtomicInteger()
        coEvery { outboxService.attempt(any()) } coAnswers {
            attempted.incrementAndGet()
            // attempt() returns false for a claim it lost or a send that failed; it is not an error
            // path, and a false must not cancel its siblings.
            attempted.get() % 2 == 0
        }

        sweeperOver(rows).sweep()

        assertEquals(10, attempted.get())
    }

    @Test
    fun `an empty batch does no work and does not throw`() {
        sweeperOver(emptyList()).sweep()
        assertTrue(true)
    }
}

package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.PermanentDeliveryException
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import com.farmerxential.agri.core.notifications.TransientDeliveryException
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxEntity
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxR2dbcRepository
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.UUID

/**
 * What the outbox decides: whether a failure is worth another go, when, and when to stop. Getting
 * any of these wrong is silent — the message simply never arrives — so they are asserted directly.
 */
class NotificationOutboxServiceTest {

    private val repository: NotificationOutboxR2dbcRepository = mockk(relaxed = true)

    private fun row(attempts: Short = 0) = NotificationOutboxEntity(
        id = UUID.randomUUID(),
        tenantId = UUID.randomUUID(),
        userId = UUID.randomUUID(),
        eventType = "UserInvited",
        channel = "EMAIL",
        destination = "someone@example.com",
        subject = "Activate",
        body = "link",
        attempts = attempts,
        dedupeKey = "user-invited:x"
    )

    private fun channelThat(behaviour: suspend () -> String?) = object : NotificationChannel {
        override val type = NotificationChannelType.EMAIL
        override fun canDeliver(recipient: Recipient) = true
        override suspend fun send(recipient: Recipient, message: RenderedMessage) = behaviour()
    }

    @Test
    fun `a successful send is recorded with the provider id`() = runTest {
        coEvery { repository.claim(any()) } returns 1
        val service = NotificationOutboxService(repository, listOf(channelThat { "provider-123" }))

        val r = row()
        assertTrue(service.attempt(r))

        coVerify(exactly = 1) { repository.markSent(r.id, "provider-123") }
    }

    @Test
    fun `losing the claim means somebody else is sending, so this caller must not`() = runTest {
        // The sweeper and the inline attempt can target the same row. If both sent, the recipient
        // gets two invites and the second one invalidates the link in the first.
        coEvery { repository.claim(any()) } returns 0
        var sends = 0
        val service = NotificationOutboxService(repository, listOf(channelThat { sends++; "id" }))

        assertFalse(service.attempt(row()))

        assertTrue(sends == 0, "must not send a row it did not claim")
        coVerify(exactly = 0) { repository.markSent(any(), any()) }
    }

    @Test
    fun `a transient failure is retried with exponential backoff`() = runTest {
        coEvery { repository.claim(any()) } returns 1
        val service = NotificationOutboxService(repository, listOf(
            channelThat { throw TransientDeliveryException("connection reset") }
        ))

        val when1 = slot<OffsetDateTime>()
        coEvery { repository.markRetry(any(), capture(when1), any()) } returns 1
        service.attempt(row(attempts = 0))
        // First retry ~30s out. Asserted as a range because the clock moves during the test.
        val delay1 = java.time.Duration.between(OffsetDateTime.now(), when1.captured).seconds
        assertTrue(delay1 in 25..31, "first retry should be ~30s, was ${delay1}s")

        val when3 = slot<OffsetDateTime>()
        coEvery { repository.markRetry(any(), capture(when3), any()) } returns 1
        service.attempt(row(attempts = 2))
        val delay3 = java.time.Duration.between(OffsetDateTime.now(), when3.captured).seconds
        assertTrue(delay3 in 115..121, "third retry should be ~120s, was ${delay3}s")
    }

    @Test
    fun `a permanent failure is not retried`() = runTest {
        // A malformed address fails identically forever; retrying it burns the attempt budget a
        // genuinely transient failure needs.
        coEvery { repository.claim(any()) } returns 1
        val service = NotificationOutboxService(repository, listOf(
            channelThat { throw PermanentDeliveryException("invalid recipient") }
        ))

        assertFalse(service.attempt(row()))

        coVerify(exactly = 1) { repository.markFailed(any(), match { it.startsWith("PERMANENT") }) }
        coVerify(exactly = 0) { repository.markRetry(any(), any(), any()) }
    }

    @Test
    fun `it gives up after the attempt budget rather than retrying forever`() = runTest {
        coEvery { repository.claim(any()) } returns 1
        val service = NotificationOutboxService(repository, listOf(
            channelThat { throw TransientDeliveryException("still down") }
        ))

        service.attempt(row(attempts = (NotificationOutboxService.MAX_ATTEMPTS - 1).toShort()))

        coVerify(exactly = 1) { repository.markFailed(any(), match { it.startsWith("GAVE_UP") }) }
    }

    @Test
    fun `an unconfigured channel fails the row instead of claiming success`() = runTest {
        // Marking it SENT would be a lie that reads as a person locked out with nothing to explain
        // why. No channel bean exists here at all — the provider was never configured.
        coEvery { repository.claim(any()) } returns 1
        val service = NotificationOutboxService(repository, emptyList())

        assertFalse(service.attempt(row()))

        coVerify(exactly = 1) { repository.markFailed(any(), match { it.startsWith("NO_CHANNEL") }) }
        coVerify(exactly = 0) { repository.markSent(any(), any()) }
    }
}

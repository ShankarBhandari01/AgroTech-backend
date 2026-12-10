package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.notifications.RenderedMessage
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.infra.notifications.LoggingEmailChannel
import com.farmerxential.agri.infra.notifications.LoggingSmsChannel
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.mock.env.MockEnvironment
import java.util.UUID

/**
 * The logging channels are the `matchIfMissing` default, so an environment that never sets
 * notifications.email.provider lands on them without saying so. What they must not do is look like
 * a delivery: their return value is written straight to notification_outbox.provider_message_id,
 * and an id there makes a row that nothing was sent for indistinguishable from one that was.
 *
 * They used to return "log-<nanoTime>".
 */
class LoggingChannelContractTest {

    private val recipient = Recipient(
        tenantId = UUID.randomUUID(),
        userId = UUID.randomUUID(),
        email = "someone@example.test",
        phone = "+2348000000000",
    )
    private val message = RenderedMessage(subject = "Subject", body = "Body")
    private val anywhereElse = MockEnvironment()

    @Test
    fun `the logging email channel reports no provider message id`() = runTest {
        assertNull(LoggingEmailChannel(anywhereElse).send(recipient, message))
    }

    @Test
    fun `the logging sms channel reports no provider message id`() = runTest {
        assertNull(LoggingSmsChannel(anywhereElse).send(recipient, message))
    }

    /**
     * Under prod, `log` is not a choice — it is what the property falls back to when nothing set
     * it. Refusing to construct fails the context, which is the only way the mistake surfaces
     * before somebody notices their password reset never arrived.
     */
    @Test
    fun `neither logging channel will start under the prod profile`() {
        val prod = MockEnvironment().apply { setActiveProfiles("prod") }

        assertThrows(IllegalArgumentException::class.java) { LoggingEmailChannel(prod) }
        assertThrows(IllegalArgumentException::class.java) { LoggingSmsChannel(prod) }
    }
}

package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.notifications.RenderedMessage
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.infra.notifications.LoggingEmailChannel
import com.farmerxential.agri.infra.notifications.LoggingSmsChannel
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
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

    @Test
    fun `the logging email channel reports no provider message id`() = runTest {
        assertNull(LoggingEmailChannel().send(recipient, message))
    }

    @Test
    fun `the logging sms channel reports no provider message id`() = runTest {
        assertNull(LoggingSmsChannel().send(recipient, message))
    }
}

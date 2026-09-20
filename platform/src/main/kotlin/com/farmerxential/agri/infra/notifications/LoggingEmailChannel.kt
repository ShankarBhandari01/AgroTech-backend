package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(name = ["notifications.email.provider"], havingValue = "log", matchIfMissing = true)
class LoggingEmailChannel : NotificationChannel {
    private val logger = LoggerFactory.getLogger(LoggingEmailChannel::class.java)
    override val type = NotificationChannelType.EMAIL
    override fun canDeliver(recipient: Recipient) = !recipient.email.isNullOrBlank()

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        logger.info("[EMAIL:log] to={} subject={} (body suppressed)", recipient.email, message.subject)
        // Null, not a fabricated id: the contract says a provider message id "when the provider
        // gives one", and nothing was handed to a provider. An id here would be written to
        // notification_outbox.provider_message_id, leaving a row indistinguishable from a real
        // delivery — which matters because this channel is the matchIfMissing default, so an
        // environment that never set notifications.email.provider silently lands on it.
        return null
    }
}

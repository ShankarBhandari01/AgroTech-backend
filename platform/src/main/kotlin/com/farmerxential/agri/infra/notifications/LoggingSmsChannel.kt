package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(name = ["notifications.sms.provider"], havingValue = "log", matchIfMissing = true)
class LoggingSmsChannel : NotificationChannel {
    private val logger = LoggerFactory.getLogger(LoggingSmsChannel::class.java)
    override val type = NotificationChannelType.SMS
    override fun canDeliver(recipient: Recipient) = !recipient.phone.isNullOrBlank()

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        logger.info("[SMS:log] to={} ({} chars, body suppressed)", recipient.phone, message.body.length)
        // Null, not a fabricated id: the contract says a provider message id "when the provider
        // gives one", and nothing was handed to a provider. An id here would be written to
        // notification_outbox.provider_message_id, leaving a row indistinguishable from a real
        // delivery — which matters because this channel is the matchIfMissing default, so an
        // environment that never set notifications.sms.provider silently lands on it.
        return null
    }
}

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
        return "log-${System.nanoTime()}"
    }
}

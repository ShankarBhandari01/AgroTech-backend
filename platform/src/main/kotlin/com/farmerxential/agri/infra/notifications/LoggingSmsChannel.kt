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
        return "log-${System.nanoTime()}"
    }
}

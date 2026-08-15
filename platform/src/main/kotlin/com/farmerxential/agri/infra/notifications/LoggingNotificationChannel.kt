package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

/**
 * The only email/SMS channel registered in dev and test.
 *
 * `notifications.email.provider` and `notifications.sms.provider` both default to `log`, so the real
 * providers' beans do not exist unless somebody deliberately sets a different value AND supplies an
 * API key. This is the main thing standing between a test run and a real message to a real person.
 *
 * It logs the destination and subject but **not the body**: an invite body contains a live
 * activation link, and application logs are the one place a credential must not end up.
 */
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

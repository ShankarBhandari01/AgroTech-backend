package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.core.env.Environment
import org.springframework.core.env.Profiles
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty(name = ["notifications.sms.provider"], havingValue = "log", matchIfMissing = true)
class LoggingSmsChannel(environment: Environment) : NotificationChannel {
    private val logger = LoggerFactory.getLogger(LoggingSmsChannel::class.java)

    init {
        // This bean exists only because notifications.sms.provider resolved to `log`, and it
        // resolves to `log` when nothing set it — so under prod that is not a choice anyone made,
        // it is a missing variable. Refusing to start is the point: the alternative is an instance
        // that accepts every sms and delivers none, which nothing downstream can detect now that
        // the outbox no longer records a provider id for it.
        require(!environment.acceptsProfiles(Profiles.of("prod"))) {
            "notifications.sms.provider is 'log' under the prod profile, so no sms would be " +
                "sent. Set NOTIFICATIONS_SMS_PROVIDER=termii (or run without the prod profile)."
        }
    }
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

package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.PermanentDeliveryException
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import com.farmerxential.agri.core.notifications.TransientDeliveryException
import jakarta.mail.AuthenticationFailedException
import jakarta.mail.internet.AddressException
import jakarta.mail.internet.InternetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.mail.MailAuthenticationException
import org.springframework.mail.MailSendException
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.MimeMessageHelper
import org.springframework.stereotype.Component

/**
 * Plain SMTP — for Hostinger Business Email, or any other mailbox provider.
 *
 * Chosen over an HTTP API when the mailbox is already paid for and its domain's SPF/DKIM are
 * already published by the host, which removes the separate domain-verification step an API
 * provider needs. What it gives up is per-message telemetry: SMTP acknowledges that the server
 * ACCEPTED the message and nothing more, so there is no provider message id to record and no
 * delivery dashboard. The outbox still answers "did we hand it over", which is the question the
 * admin screen asks.
 *
 * Registered only when `notifications.email.provider=smtp`.
 */
@Component
@ConditionalOnProperty(name = ["notifications.email.provider"], havingValue = "smtp")
class SmtpEmailChannel(
    private val sender: JavaMailSender,
    @param:Value("\${notifications.email.from}") private val from: String
) : NotificationChannel {

    private val logger = LoggerFactory.getLogger(SmtpEmailChannel::class.java)

    override val type = NotificationChannelType.EMAIL

    override fun canDeliver(recipient: Recipient) = !recipient.email.isNullOrBlank()

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        val to = recipient.email ?: throw PermanentDeliveryException("No email address on recipient")

        return withContext(Dispatchers.IO) {
            try {
                val mime = sender.createMimeMessage()
                val helper = MimeMessageHelper(mime, false, Charsets.UTF_8.name())
                helper.setTo(to)
                helper.setSubject(message.subject ?: "Notification")
                helper.setText(message.body, false)
                helper.setFrom(InternetAddress(from, message.fromName ?: "", Charsets.UTF_8.name()))
                message.replyTo?.takeIf { it.isNotBlank() }?.let { helper.setReplyTo(it) }

                sender.send(mime)
                logger.debug("SMTP accepted message for {}", to)
                // SMTP returns no durable id. Null is honest; the outbox records the SENT state.
                null
            } catch (e: MailAuthenticationException) {
                // Bad mailbox credentials fail identically on every retry.
                throw PermanentDeliveryException("SMTP authentication failed — check spring.mail credentials", e)
            } catch (e: AuthenticationFailedException) {
                throw PermanentDeliveryException("SMTP authentication failed — check spring.mail credentials", e)
            } catch (e: AddressException) {
                throw PermanentDeliveryException("Malformed address: ${e.message}", e)
            } catch (e: MailSendException) {
                // A 5xx from the server is terminal; anything else (greylisting, connection reset,
                // 4xx) is worth another go.
                val text = e.message.orEmpty()
                if (PERMANENT_MARKERS.any { text.contains(it, ignoreCase = true) }) {
                    throw PermanentDeliveryException("SMTP rejected the message: $text", e)
                }
                throw TransientDeliveryException("SMTP send failed: $text", e)
            } catch (e: Exception) {
                throw TransientDeliveryException("SMTP send failed: ${e.message}", e)
            }
        }
    }

    private companion object {
        /** Server responses that no retry will change. */
        val PERMANENT_MARKERS = listOf(
            "550", "551", "553", "554", "user unknown", "no such user", "does not exist"
        )
    }
}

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
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.mail.javamail.MimeMessageHelper
import org.springframework.stereotype.Component
import java.util.Properties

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
    @Value("\${notifications.email.smtp.host}") private val host: String,
    @Value("\${notifications.email.smtp.port:587}") private val port: Int,
    @Value("\${notifications.email.smtp.username}") private val username: String,
    @Value("\${notifications.email.smtp.password}") private val password: String,
    @Value("\${notifications.email.from}") private val from: String,
    @Value("\${notifications.email.smtp.starttls:true}") private val startTls: Boolean
) : NotificationChannel {

    private val logger = LoggerFactory.getLogger(SmtpEmailChannel::class.java)

    private val sender = JavaMailSenderImpl().apply {
        this.host = this@SmtpEmailChannel.host
        this.port = this@SmtpEmailChannel.port
        this.username = this@SmtpEmailChannel.username
        this.password = this@SmtpEmailChannel.password
        this.javaMailProperties = Properties().apply {
            put("mail.smtp.auth", "true")
            // 587 + STARTTLS is the submission standard; 465 is implicit TLS and needs the socket
            // factory instead. Both are allowed out of GCP, unlike port 25.
            if (startTls) put("mail.smtp.starttls.enable", "true") else put("mail.smtp.ssl.enable", "true")
            put("mail.smtp.starttls.required", startTls.toString())
            // Without explicit timeouts JavaMail waits indefinitely, which would pin an outbox row
            // in SENDING until the reclaim sweep noticed rather than failing into the retry schedule.
            put("mail.smtp.connectiontimeout", CONNECT_TIMEOUT_MS.toString())
            put("mail.smtp.timeout", READ_TIMEOUT_MS.toString())
            put("mail.smtp.writetimeout", READ_TIMEOUT_MS.toString())
        }
    }

    override val type = NotificationChannelType.EMAIL

    override fun canDeliver(recipient: Recipient) = !recipient.email.isNullOrBlank()

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        val to = recipient.email ?: throw PermanentDeliveryException("No email address on recipient")

        // JavaMail is blocking to the core. Called straight from a suspend function it would block a
        // Netty event loop, the same fault that deadlocked the dispatcher earlier in this codebase.
        return withContext(Dispatchers.IO) {
            try {
                val mime = sender.createMimeMessage()
                val helper = MimeMessageHelper(mime, false, Charsets.UTF_8.name())
                helper.setTo(to)
                helper.setSubject(message.subject ?: "Notification")
                helper.setText(message.body, false)
                // The ADDRESS is always the authenticated mailbox — a server will refuse to send as
                // a domain it does not host, and forging it fails SPF at the recipient anyway. Only
                // the display NAME carries the organisation.
                helper.setFrom(InternetAddress(from, message.fromName ?: "", Charsets.UTF_8.name()))
                message.replyTo?.takeIf { it.isNotBlank() }?.let { helper.setReplyTo(it) }

                sender.send(mime)
                logger.debug("SMTP accepted message for {}", to)
                // SMTP returns no durable id. Null is honest; the outbox records the SENT state.
                null
            } catch (e: MailAuthenticationException) {
                // Bad mailbox credentials fail identically on every retry.
                throw PermanentDeliveryException("SMTP authentication failed for $username", e)
            } catch (e: AuthenticationFailedException) {
                throw PermanentDeliveryException("SMTP authentication failed for $username", e)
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
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        /** Server responses that no retry will change. */
        val PERMANENT_MARKERS = listOf(
            "550", "551", "553", "554", "user unknown", "no such user", "does not exist"
        )
    }
}

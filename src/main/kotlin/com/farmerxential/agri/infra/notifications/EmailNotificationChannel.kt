package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.PermanentDeliveryException
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import com.farmerxential.agri.core.notifications.TransientDeliveryException
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.HttpStatusCode
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientResponseException
import java.time.Duration

/**
 * Resend's HTTP API. Plain text only — nothing here needs layout, and text from a young sending
 * domain gets better inbox placement than HTML.
 *
 * Registered only when `notifications.email.provider=resend`. Anywhere else (dev, test, and any
 * deployment where nobody set it) the logging channel takes this slot, so a real message cannot
 * leave by accident.
 */
@Component
@ConditionalOnProperty(name = ["notifications.email.provider"], havingValue = "resend")
class EmailNotificationChannel(
    webClientBuilder: WebClient.Builder,
    @Value("\${notifications.email.api-key}") private val apiKey: String,
    @Value("\${notifications.email.from}") private val from: String
) : NotificationChannel {

    private val logger = LoggerFactory.getLogger(EmailNotificationChannel::class.java)
    private val client = webClientBuilder.baseUrl("https://api.resend.com").build()

    override val type = NotificationChannelType.EMAIL

    override fun canDeliver(recipient: Recipient) = !recipient.email.isNullOrBlank()

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        val to = recipient.email ?: throw PermanentDeliveryException("No email address on recipient")

        return try {
            val response = client.post()
                .uri("/emails")
                .header("Authorization", "Bearer $apiKey")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(
                    buildMap {
                        // Display name carries the organisation; the address stays on the verified
                        // sending domain, because a provider will only send from a domain whose
                        // DKIM/SPF it publishes.
                        put("from", message.fromName?.takeIf { it.isNotBlank() }
                            ?.let { "\"" + it.replace("\"", "") + "\" <" + from + ">" } ?: from)
                        put("to", listOf(to))
                        put("subject", message.subject ?: "Notification")
                        put("text", message.body)
                        // A reply reaches the organisation rather than an unread no-reply mailbox.
                        message.replyTo?.takeIf { it.isNotBlank() }?.let { put("reply_to", it) }
                    }
                )
                .retrieve()
                .bodyToMono(Map::class.java)
                // A provider that never answers must not pin an outbox row in SENDING until the
                // reclaim sweep notices; failing fast puts it back in the retry schedule instead.
                .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
                .awaitSingleOrNull()

            (response?.get("id") as? String).also {
                logger.debug("Email accepted by Resend for {} (id={})", to, it)
            }
        } catch (e: WebClientResponseException) {
            throw e.toDeliveryException()
        } catch (e: Exception) {
            // Timeouts, DNS, connection resets — all worth another go.
            throw TransientDeliveryException("Email send failed: ${e.message}", e)
        }
    }

    /**
     * 4xx is the caller's fault and will fail identically forever — a malformed address, a rejected
     * sending domain. Retrying those burns the attempt budget that a genuinely transient failure
     * needs. 429 is the exception: it explicitly means "later", which is what backoff does.
     */
    private fun WebClientResponseException.toDeliveryException(): RuntimeException {
        val body = responseBodyAsString.take(300)
        return if (statusCode.is4xxClientError && statusCode != HttpStatusCode.valueOf(429)) {
            PermanentDeliveryException("Resend rejected the message (${statusCode.value()}): $body", this)
        } else {
            TransientDeliveryException("Resend unavailable (${statusCode.value()}): $body", this)
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_SECONDS = 10L
    }
}

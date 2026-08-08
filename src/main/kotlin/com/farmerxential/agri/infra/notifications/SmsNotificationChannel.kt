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
 * Termii, for Nigerian numbers. Registered only when `notifications.sms.provider=termii`.
 *
 * SMS is a fallback for users with no email address, never a companion to it — see the dispatcher's
 * channel selection.
 */
@Component
@ConditionalOnProperty(name = ["notifications.sms.provider"], havingValue = "termii")
class SmsNotificationChannel(
    webClientBuilder: WebClient.Builder,
    @Value("\${notifications.sms.api-key}") private val apiKey: String,
    @Value("\${notifications.sms.sender-id}") private val senderId: String
) : NotificationChannel {

    private val logger = LoggerFactory.getLogger(SmsNotificationChannel::class.java)
    private val client = webClientBuilder.baseUrl("https://api.ng.termii.com").build()

    override val type = NotificationChannelType.SMS

    override fun canDeliver(recipient: Recipient) = !recipient.phone.isNullOrBlank()

    override suspend fun send(recipient: Recipient, message: RenderedMessage): String? {
        val to = recipient.phone?.let(::toE164)
            ?: throw PermanentDeliveryException("No phone number on recipient")

        return try {
            val response = client.post()
                .uri("/api/sms/send")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(
                    mapOf(
                        "to" to to,
                        "from" to senderId,
                        "sms" to message.body,
                        "type" to "plain",
                        // "dnd" routes around Nigeria's Do-Not-Disturb registry, which otherwise
                        // silently drops messages to most subscribers. An activation link is
                        // transactional, not marketing, so this is the correct route for it.
                        "channel" to "dnd",
                        "api_key" to apiKey
                    )
                )
                .retrieve()
                .bodyToMono(Map::class.java)
                .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
                .awaitSingleOrNull()

            (response?.get("message_id") as? String).also {
                logger.debug("SMS accepted by Termii for {} (id={})", to, it)
            }
        } catch (e: WebClientResponseException) {
            val body = e.responseBodyAsString.take(300)
            throw if (e.statusCode.is4xxClientError && e.statusCode != HttpStatusCode.valueOf(429)) {
                PermanentDeliveryException("Termii rejected the message (${e.statusCode.value()}): $body", e)
            } else {
                TransientDeliveryException("Termii unavailable (${e.statusCode.value()}): $body", e)
            }
        } catch (e: Exception) {
            throw TransientDeliveryException("SMS send failed: ${e.message}", e)
        }
    }

    /**
     * `users.phone` is free text and verified nowhere, so it arrives in whatever shape the admin
     * typed. Termii wants no leading `+`. Local Nigerian format (0803...) is normalised to the
     * country code; anything else is passed through with separators stripped rather than guessed at
     * — a wrong guess sends someone else's activation link to a real handset.
     */
    private fun toE164(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("234") -> digits
            digits.startsWith("0") && digits.length == 11 -> "234${digits.drop(1)}"
            else -> digits
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_SECONDS = 10L
    }
}

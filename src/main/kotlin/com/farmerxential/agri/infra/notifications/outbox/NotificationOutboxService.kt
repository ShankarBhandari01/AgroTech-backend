package com.farmerxential.agri.infra.notifications.outbox

import com.farmerxential.agri.core.notifications.NotificationChannel
import com.farmerxential.agri.core.notifications.NotificationChannelType
import com.farmerxential.agri.core.notifications.PermanentDeliveryException
import com.farmerxential.agri.core.notifications.Recipient
import com.farmerxential.agri.core.notifications.RenderedMessage
import com.farmerxential.agri.core.notifications.TransientDeliveryException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Owns durability and retry for one outbox row.
 *
 * The channels do the talking; this decides whether a failure is worth another go, when, and when
 * to stop and let a human know instead.
 */
@Service
class NotificationOutboxService(
    private val repository: NotificationOutboxR2dbcRepository,
    channels: List<NotificationChannel>
) {
    private val logger = LoggerFactory.getLogger(NotificationOutboxService::class.java)

    /**
     * Indexed by type from whatever Spring found. Adding a provider is one @Component; removing one
     * is deleting a file. A channel whose @ConditionalOnProperty is unmet is simply absent here,
     * and [attempt] then fails the row honestly rather than reporting a send that never happened.
     */
    private val byType: Map<NotificationChannelType, NotificationChannel> = channels.associateBy { it.type }

    init {
        logger.info("Notification channels registered: {}", byType.keys.joinToString().ifEmpty { "NONE" })
    }

    /**
     * Try to deliver one row, if this caller can claim it.
     *
     * The claim is what makes it safe for the inline attempt and the sweeper to race for the same
     * row: exactly one of them flips PENDING -> SENDING and earns the right to send.
     *
     * @return true if this call delivered the message.
     */
    suspend fun attempt(row: NotificationOutboxEntity): Boolean {
        if (repository.claim(row.id) == 0L) return false

        val channel = byType[runCatching { NotificationChannelType.valueOf(row.channel) }.getOrNull()]
        if (channel == null) {
            // No provider configured for this channel. Terminal, and deliberately NOT marked SENT:
            // a silent lie here is a person locked out with nothing in the system to explain it.
            repository.markFailed(row.id, "NO_CHANNEL: ${row.channel} is not configured")
            logger.warn("Notification {} has no channel for {} — marked FAILED", row.id, row.channel)
            return false
        }

        return try {
            val providerId = channel.send(row.toRecipient(), row.toMessage())
            repository.markSent(row.id, providerId)
            true
        } catch (e: PermanentDeliveryException) {
            repository.markFailed(row.id, "PERMANENT: ${e.message}".take(MAX_ERROR_LEN))
            logger.warn("Notification {} permanently failed on {}: {}", row.id, row.channel, e.message)
            false
        } catch (e: Exception) {
            // Anything not explicitly permanent is treated as retryable. Getting this backwards in
            // the safe direction costs a few retries; the other way loses the message.
            val attempts = row.attempts + 1
            if (attempts >= MAX_ATTEMPTS) {
                repository.markFailed(row.id, "GAVE_UP after $attempts: ${e.message}".take(MAX_ERROR_LEN))
                logger.error("Notification {} exhausted {} attempts on {}", row.id, attempts, row.channel, e)
            } else {
                val delay = BASE_BACKOFF_SECONDS shl (attempts - 1)   // 30s, 1m, 2m, 4m, 8m
                repository.markRetry(
                    row.id,
                    OffsetDateTime.now().plusSeconds(delay),
                    "TRANSIENT: ${e.message}".take(MAX_ERROR_LEN)
                )
                logger.warn("Notification {} attempt {} failed, retrying in {}s", row.id, attempts, delay)
            }
            false
        }
    }

    private fun NotificationOutboxEntity.toRecipient() = Recipient(
        tenantId = tenantId,
        userId = userId,
        // The destination was resolved and frozen at dispatch. Re-reading the user here would let a
        // profile edit between attempts redirect a message that is already partly delivered.
        email = destination.takeIf { channel == NotificationChannelType.EMAIL.name },
        phone = destination.takeIf { channel == NotificationChannelType.SMS.name }
    )

    private fun NotificationOutboxEntity.toMessage() =
        RenderedMessage(subject = subject, body = body, fromName = fromName, replyTo = replyTo)

    companion object {
        /** Five attempts spans about fifteen minutes. Past that a human needs to know, not a retry. */
        const val MAX_ATTEMPTS = 5
        private const val BASE_BACKOFF_SECONDS = 30L
        private const val MAX_ERROR_LEN = 500
    }
}

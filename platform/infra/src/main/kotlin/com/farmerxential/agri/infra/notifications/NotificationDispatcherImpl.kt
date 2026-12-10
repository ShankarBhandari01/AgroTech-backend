package com.farmerxential.agri.infra.notifications

import com.farmerxential.agri.core.notifications.*

import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.NotificationInboxWriter
import com.farmerxential.agri.core.notifications.RealtimeNotificationPublisher
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxR2dbcRepository
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxService
import com.farmerxential.agri.infra.notifications.outbox.OutboxStatus
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.toList
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Turns an event into outbox rows and tries to deliver them.
 *
 * Recipient resolution happens here, once, so channels stay stateless. Rendering happens here too,
 * not at send time: re-rendering on a retry could mint a different activation link from the one an
 * earlier attempt may already have delivered.
 *
 * ## Why this is called directly and not through ApplicationEventPublisher
 *
 * It was, briefly, and it deadlocked. Neither @EventListener shape works in WebFlux:
 *
 * - a **suspending** listener is subscribed and abandoned — it runs detached, in undefined order,
 *   possibly before the publisher's transaction commits, and its exceptions become log lines;
 * - a **blocking** listener runs `runBlocking` on the publisher's thread, which here is a Netty
 *   event loop. Verified: the user was created, the token was issued on `reactor-tcp-nio-4`, and
 *   the request then hung forever with no outbox row, because the R2DBC work inside needed the
 *   very loop that was blocked waiting for it.
 *
 * Callers are already suspend functions, so [dispatch] is simply called. That keeps the guarantee
 * the listener was there to provide — the outbox row exists before the caller returns, so the
 * status reported to the admin is truthful — with one less moving part and no thread to block.
 *
 * ## Why dispatch must happen OUTSIDE the transaction
 *
 * `@TransactionalEventListener(AFTER_COMMIT)` is the textbook answer and does NOT work here: it
 * binds to TransactionSynchronizationManager, which is thread-local, while reactive transactions
 * carry their state in the Reactor context. The AFTER_COMMIT phase simply never fires.
 *
 * So the rule is: **dispatch from the caller of the transactional method, never from inside it.**
 * `UsersServiceImpl.createUser` dispatches after `registerUserUseCase.execute(...)` (which is
 * `@Transactional`) has returned and committed. Move it inside and an invite goes out for a user
 * that a later rollback deletes. Please do not "tidy" this into @TransactionalEventListener.
 */
@Component
class NotificationDispatcherImpl(
    private val users: com.farmerxential.agri.contracts.identity.UserDirectory,
    private val tenants: com.farmerxential.agri.contracts.tenant.TenantDirectory,
    private val templates: NotificationTemplates,
    private val repository: NotificationOutboxR2dbcRepository,
    private val outboxService: NotificationOutboxService,
    private val objectMapper: ObjectMapper,
    private val inbox: NotificationInboxWriter,
    private val realtime: RealtimeNotificationPublisher
) : NotificationDispatcher {
    private val logger = LoggerFactory.getLogger(NotificationDispatcherImpl::class.java)

    override suspend fun dispatch(event: NotificationEvent) {
        // Inbox first, and deliberately not inside the outbox's retry machinery. The outbox exists
        // for external providers that fail transiently; this is a local INSERT into the same
        // database as the row the notification is about. It either commits or it does not.
        writeInbox(event)
        publishRealtime(event)

        val userId = event.targetUserId()
        val user = userId?.let { users.findById(it) }
        val recipient = Recipient(
            tenantId = event.tenantId,
            userId = userId,
            email = user?.email?.takeIf { it.isNotBlank() },
            phone = user?.phone?.takeIf { it.isNotBlank() }
        )

        val channels = selectChannels(event, recipient)
        if (channels.isEmpty()) {
            if (event.writesToInbox) {
                // Inbox-only events route zero channels through this outbox on purpose (see
                // selectChannels) — the inbox row IS the delivery. Nothing failed here.
                return
            }
            // Written down rather than dropped: the admin needs to know to fall back to reading the
            // activation link out, and silence would look identical to success.
            writeRow(event, recipient, NotificationChannelType.EMAIL, status = OutboxStatus.FAILED,
                error = "NO_CHANNEL: recipient has no email or phone")
            logger.warn("No deliverable channel for {} — recorded as FAILED", event.dedupeKey)
            return
        }

        for (channel in channels) {
            val id = writeRow(event, recipient, channel, status = OutboxStatus.PENDING, error = null) ?: continue
            // Inline first attempt: the sweeper would work, but every invite would be up to 15
            // seconds late and the admin's screen could not tell them what happened.
            repository.findById(id)?.let { outboxService.attempt(it) }
        }
    }

    /**
     * Fan out to the audience. Resolved ONCE, here, so the recipient list is frozen at dispatch —
     * a later role change must not retroactively add or remove somebody's history.
     *
     * Push the live copy, if this event has one.
     *
     * The audience is overwritten from the event rather than trusted from the payload, so an event
     * cannot describe one audience to the inbox and a different one to the socket. That divergence
     * is the whole reason producers no longer build payloads themselves.
     *
     * Best-effort by design and NOT routed through the outbox: there is no provider to retry
     * against, and re-sending in thirty seconds would reach a different set of connected people.
     * The inbox row written above is what makes a missed push recoverable.
     */
    private fun publishRealtime(event: NotificationEvent) {
        val payload = event.realtimePayload() ?: return
        runCatching {
            realtime.broadcastStatus(
                payload.copy(
                    audienceRoles = event.audienceRoles,
                    targetUserId = event.audienceUserId?.toString()
                )
            )
        }
            .onFailure { logger.error("Realtime publish failed for {}: {}", event.dedupeKey, it.message, it) }
    }

    private suspend fun writeInbox(event: NotificationEvent) {
        if (!event.writesToInbox) return

        // A named recipient short-circuits the role fan-out entirely: the event already knows who
        // this is for, and resolving an audience would be a query that can only widen the answer.
        val recipientIds = event.audienceUserId?.let { listOf(it) }
            ?: runCatching { users.findByRolesInTenant(event.tenantId, event.audienceRoles).map { it.id } }
                .getOrElse {
                    logger.error("Could not resolve inbox audience for {}: {}", event.dedupeKey, it.message)
                    return
                }

        if (recipientIds.isEmpty()) {
            logger.warn("No inbox recipients for {} (roles={})", event.dedupeKey, event.audienceRoles)
            return
        }

        val entries = recipientIds.map { recipientId ->
            InboxEntry(
                tenantId = event.tenantId,
                userId = recipientId,
                eventType = event::class.simpleName ?: "Unknown",
                severity = event.severity,
                title = event.inboxTitle,
                body = event.inboxBody,
                link = event.inboxLink,
                dedupeKey = event.dedupeKey
            )
        }

        // Never let the inbox take down delivery: an invite that reaches somebody's email but not
        // their bell menu is a far better outcome than one that reaches neither.
        runCatching { inbox.write(entries) }
            .onSuccess { logger.debug("Inbox: {} of {} entries written for {}", it, entries.size, event.dedupeKey) }
            .onFailure { logger.error("Inbox write failed for {}: {}", event.dedupeKey, it.message, it) }
    }

    /**
     * Which channels this event goes out on.
     *
     * SMS is a FALLBACK, never a companion to email: sending both doubles what an interception buys
     * an attacker and costs money per message, to tell one person one thing twice.
     */
    private fun selectChannels(event: NotificationEvent, recipient: Recipient): List<NotificationChannelType> =
        when (event) {
            is UserInvited, is PasswordResetRequested -> when {
                recipient.email != null -> listOf(NotificationChannelType.EMAIL)
                recipient.phone != null -> listOf(NotificationChannelType.SMS)
                else -> emptyList()
            }
            // Inbox-only events: never routed through this transactional outbox. A future task
            // dispatches these via the inbox writer instead of NotificationDispatcher.dispatch.
            // Realtime-only events. No external provider is involved, so the outbox — which exists
            // to retry a provider that failed transiently — has nothing to do for them. dispatch()
            // treats an empty channel list as success when writesToInbox or a realtime payload is
            // present, rather than as a NO_CHANNEL dead letter.
            is FarmerPendingReview, is FarmerSubmittedForReview, is UserAccountStatusChanged, is FarmerReviewDecided, is HighRiskFarmerDetected,
            is PredictionRunning, is PredictionCompleted, is PredictionFailed -> emptyList()
        }

    /** @return the new row's id, or null when an identical notification already exists. */
    private suspend fun writeRow(
        event: NotificationEvent,
        recipient: Recipient,
        channel: NotificationChannelType,
        status: String,
        error: String?
    ): UUID? {
        // Sender identity is the ORGANISATION's, resolved once here so channels stay stateless and
        // so a later edit to the tenant cannot change a message that has already been rendered.
        val tenant = runCatching { tenants.findTenant(event.tenantId) }.getOrNull()
        val message = templates.render(event, channel).copy(
            fromName = tenant?.name,
            replyTo = tenant?.email
        )
        val id = UUID.randomUUID()
        val inserted = repository.insertIfAbsent(
            id = id,
            tenantId = event.tenantId,
            userId = recipient.userId,
            eventType = event::class.simpleName ?: "Unknown",
            channel = channel.name,
            destination = when (channel) {
                NotificationChannelType.EMAIL -> recipient.email
                NotificationChannelType.SMS -> recipient.phone
            },
            subject = message.subject,
            fromName = message.fromName,
            replyTo = message.replyTo,
            body = message.body,
            // Always null today. RenderedMessage carried a `data` map for this column that no
            // template ever populated — it was written for the WEBSOCKET channel that never
            // existed. The column stays for a template that wants it; the dead field does not.
            payload = null,
            status = status,
            lastError = error,
            dedupeKey = event.dedupeKey
        )
        // 0 rows means the UNIQUE (dedupe_key, channel) rejected it — a double-submitted create, or
        // a retried POST. Someone else owns this notification; that is success, not an error.
        if (inserted == 0L) {
            logger.debug("Notification {} on {} already exists — skipping", event.dedupeKey, channel)
            return null
        }
        return id
    }

    private fun NotificationEvent.targetUserId(): UUID? = when (this) {
        is UserInvited -> userId
        is PasswordResetRequested -> userId
        // Audience-targeted rather than addressed to one person, so there is no single recipient
        // to resolve an email or phone number from.
        is FarmerPendingReview, is FarmerSubmittedForReview, is UserAccountStatusChanged, is FarmerReviewDecided, is HighRiskFarmerDetected,
        is PredictionRunning, is PredictionCompleted, is PredictionFailed -> null
    }

    /** Live outbox rows for one notification, so the API can report what actually happened. */
    override suspend fun statusOf(dedupeKey: String): List<Pair<String, String>> =
        repository.findByDedupeKey(dedupeKey).toList().map { it.channel to it.status }
}

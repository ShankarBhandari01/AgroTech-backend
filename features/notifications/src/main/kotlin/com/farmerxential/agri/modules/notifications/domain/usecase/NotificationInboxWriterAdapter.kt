package com.farmerxential.agri.modules.notifications.domain.usecase

import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.NotificationInboxWriter
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * The feature module's side of the foundation's [NotificationInboxWriter]. Spring injects this
 * into NotificationDispatcher, which knows only the interface — that is what keeps the foundation
 * from naming a feature module (architecture rule 1) while the feature keeps the table (rule 7).
 */
@Component
class NotificationInboxWriterAdapter(
    private val repository: NotificationRepositoryPort,
    private val objectMapper: ObjectMapper = ObjectMapper()
) : NotificationInboxWriter {

    private val logger = LoggerFactory.getLogger(NotificationInboxWriterAdapter::class.java)

    override suspend fun write(entries: List<InboxEntry>): Int {
        if (entries.isEmpty()) return 0
        var written = 0
        for (entry in entries) {
            val inserted = repository.insertIfAbsent(
                Notification(
                    tenantId = entry.tenantId,
                    userId = entry.userId,
                    eventType = entry.eventType,
                    severity = entry.severity,
                    title = entry.title,
                    body = entry.body,
                    link = entry.link,
                    payload = entry.payload.takeIf { it.isNotEmpty() }?.let { objectMapper.writeValueAsString(it) },
                    dedupeKey = entry.dedupeKey
                )
            )
            if (inserted) written++
        }
        if (written < entries.size) {
            // Not a warning: the gap is the dedupe constraint doing its job on a redispatch.
            logger.debug("Inbox write: {} of {} entries were new", written, entries.size)
        }
        return written
    }
}

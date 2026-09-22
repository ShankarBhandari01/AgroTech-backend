package com.farmerxential.agri.contracts.notification

/**
 * The seam between the dispatcher (foundation) and the inbox (feature). Batched: one event fans out
 * to every admin in a tenant.
 *
 * @return rows actually inserted. Fewer than `entries.size` means dedupe rejected the difference,
 *         which is success — it is what makes a redispatch idempotent.
 */
interface NotificationInboxWriter {
    suspend fun write(entries: List<InboxEntry>): Int
}

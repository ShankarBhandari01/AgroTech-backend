package com.farmerxential.agri.contracts.notification

/**
 * The seam between the dispatcher (foundation) and the inbox (feature module).
 *
 * Batched, because a single event fans out to every admin in a tenant and a row-at-a-time insert
 * would be the N+1 that batching exists to avoid.
 *
 * @return how many rows were actually inserted. Lower than `entries.size` means the dedupe
 *         constraint rejected the difference, which is success, not failure — it is what makes a
 *         redispatch idempotent.
 */
interface NotificationInboxWriter {
    suspend fun write(entries: List<InboxEntry>): Int
}

package com.farmerxential.agri.infra.notifications.outbox

/** Terminal and non-terminal states, kept out of string literals scattered through the code. */
object OutboxStatus {
    const val PENDING = "PENDING"
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val FAILED = "FAILED"
}

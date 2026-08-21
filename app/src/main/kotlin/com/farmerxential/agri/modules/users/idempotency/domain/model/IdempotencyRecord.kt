package com.farmerxential.agri.modules.users.idempotency.domain.model

import java.util.UUID

/**
 * A claim someone else already holds.
 *
 * [resultUserId] null means the first attempt has not finished — in flight, or rolled back and the
 * row not yet cleaned up. That is deliberately distinguishable from a completed replay, because the
 * two owe the caller different answers: "wait" versus "here is what you already created".
 */
data class IdempotencyRecord(
    val requestHash: String,
    val resultUserId: UUID?
)

package com.farmerxential.agri.modules.users.idempotency.domain.port

import com.farmerxential.agri.modules.users.idempotency.domain.model.IdempotencyRecord
import java.util.UUID

interface IdempotencyKeyRepositoryPort {

    /**
     * Take the key for this request, or report who already has it.
     *
     * Returns null when the caller won the claim and may proceed. Returns the existing
     * [IdempotencyRecord] when somebody got there first — the caller then decides between replaying
     * its result, refusing a request still in flight, and rejecting a key reused for a different body.
     *
     * Must not abort the calling transaction when it loses, or the loser cannot read the winner's
     * result — which is the entire point.
     */
    suspend fun claim(
        tenantId: UUID,
        endpoint: String,
        key: String,
        createdBy: UUID,
        requestHash: String
    ): IdempotencyRecord?

    /** Record what the claimed request produced, so a later replay can return it. */
    suspend fun recordResult(tenantId: UUID, endpoint: String, key: String, userId: UUID)

    /** Platform-scoped: the nightly purge. Returns rows removed. */
    suspend fun purgeExpired(): Long
}

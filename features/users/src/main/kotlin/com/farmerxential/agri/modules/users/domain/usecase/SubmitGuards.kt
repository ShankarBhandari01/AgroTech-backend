package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.idempotency.domain.port.IdempotencyKeyRepositoryPort
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.security.MessageDigest
import java.util.UUID

/**
 * The two things registration checks before it creates anybody.
 *
 * Top-level functions rather than private methods on RegisterUserUseCase: that class already takes
 * fourteen constructor dependencies, and these are the parts most worth asserting directly — a test
 * for either should not have to build the entire registration transaction first.
 *
 * Both are called INSIDE the use case's `@Transactional` block, so a rollback undoes them. That is
 * deliberate for the idempotency claim in particular: a registration that failed must be retryable
 * with the same key, and a claim committed separately would burn the key on any error.
 */

/** The operation an idempotency key is scoped to. Part of the key's identity — see V46. */
const val REGISTRATION_ENDPOINT = "POST /admin-dashboard/users"

/**
 * Consume the draft this registration came from, or refuse the registration.
 *
 * The farmer and the draft's disappearance commit together: there is no window where the farmer
 * exists and the draft still offers to create them again, and none where the draft is gone but the
 * registration then failed.
 */
suspend fun spendDraft(
    drafts: RegistrationDraftRepositoryPort,
    draftId: UUID,
    tenantId: UUID,
    ownerId: UUID
) {
    if (!drafts.deleteOwned(draftId, tenantId, ownerId)) {
        throw ResponseStatusException(HttpStatus.CONFLICT, "This draft was already submitted")
    }
}

/**
 * Take the idempotency key for this registration.
 *
 * Returns null when the key is ours and the caller should go on and create the farmer. Returns the
 * id of an already-created farmer when this is a replay — the caller returns that person rather than
 * making a second one, because the operator's intent succeeded and a lost response is not a failure
 * they should have to think about.
 *
 * Throws 409 in two cases that are NOT replays:
 *  - the first attempt is still running (nothing recorded yet), so there is no result to hand back
 *  - the key arrived with a different request body, which means a client reused a key across two
 *    different farmers. Replaying there would return the wrong person and quietly lose the second.
 */
suspend fun claimRegistration(
    keys: IdempotencyKeyRepositoryPort,
    tenantId: UUID,
    ownerId: UUID,
    key: String,
    requestHash: String
): UUID? {
    val existing = keys.claim(tenantId, REGISTRATION_ENDPOINT, key, ownerId, requestHash) ?: return null

    if (existing.requestHash != requestHash) {
        throw ResponseStatusException(
            HttpStatus.CONFLICT,
            "This Idempotency-Key was already used for a different registration"
        )
    }

    return existing.resultUserId
        ?: throw ResponseStatusException(
            HttpStatus.CONFLICT,
            "A registration with this Idempotency-Key is still in progress"
        )
}

/** Stable fingerprint of a request body, so a reused key carrying different data is detectable. */
fun requestFingerprint(serialized: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(serialized.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

package com.farmerxential.agri.contracts.identity

import java.util.UUID

/**
 * The auth-owned operations a feature performs on an account it administers: a reference number, an
 * invite link, and revoking sessions.
 *
 * Implemented by `auth`, whose tokens, counters and session store these are.
 */
interface AccountLifecycle {

    /** The tenant's next reference number for someone holding [roleNames]; null when no series applies. */
    suspend fun generateReferenceNumber(tenantId: UUID, roleNames: Collection<String>): String?

    /** Mint an activation or password-reset link, invalidating any live one for the same purpose. */
    suspend fun issueInvite(
        tenantId: UUID,
        userId: UUID,
        purpose: String,
        createdBy: UUID? = null,
    ): IssuedInvite

    /** Drop every live session for a person — after a disable, a role change or a delete. */
    suspend fun revokeAllSessions(userId: String)

    companion object {
        const val PURPOSE_ACTIVATION = "ACTIVATION"
        const val PURPOSE_PASSWORD_RESET = "PASSWORD_RESET"
    }
}

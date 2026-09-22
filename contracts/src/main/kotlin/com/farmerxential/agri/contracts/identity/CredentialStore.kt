package com.farmerxential.agri.contracts.identity

import java.util.UUID

/**
 * The credential side of a user record, for `auth` — which signs people in but no longer owns the
 * users table.
 *
 * Deliberately three methods. Everything else auth used to reach for (create, list, filter, delete)
 * is user administration and belongs to the feature that owns the rows.
 */
interface CredentialStore {

    /** Credentials and roles for a sign-in attempt. Null when no such account exists in the tenant. */
    suspend fun authenticate(tenantId: UUID, email: String): AuthUserProjection?

    /** The assembled profile behind `GET /auth/me` and every permission check. */
    suspend fun currentUserProfile(userId: UUID): CurrentUserProjection?

    /** Identity for a refreshed token. Null when the account is gone. */
    suspend fun findTokenSubject(userId: UUID): TokenSubject?

    /**
     * Set a new password hash and activate the account, as one write.
     *
     * Activation is part of it because a pending user is created disabled: setting a password
     * without enabling would leave them able to sign in and be refused. False when no such user.
     */
    suspend fun setPasswordAndActivate(userId: UUID, passwordHash: String): Boolean
}

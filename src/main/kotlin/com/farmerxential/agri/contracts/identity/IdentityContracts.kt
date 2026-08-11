package com.farmerxential.agri.contracts.identity

import java.util.UUID

/**
 * Who a person is, for features that only need to name them.
 *
 * Named `identity` rather than `auth` because that is the question being answered: several modules
 * need to turn a user id into something a human can read, and none of them are doing authentication
 * when they do it. Today the implementation lives in `auth` (which owns `UserRepositoryPort`) while
 * user management lives in `users` — this contract is deliberately indifferent to that split.
 */

/** A person, reduced to what it takes to display them. */
data class UserBrief(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
)

/**
 * Batched id -> person lookup.
 *
 * Batched rather than single-id on purpose: every current caller is resolving the actors of a whole
 * page of rows, and a per-row lookup is the N+1 this replaced.
 */
interface UserDirectory {
    suspend fun findAllById(ids: Collection<UUID>): List<UserBrief>
}

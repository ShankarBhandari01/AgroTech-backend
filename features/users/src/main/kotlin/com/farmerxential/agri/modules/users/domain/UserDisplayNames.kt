package com.farmerxential.agri.modules.users.domain

import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import kotlinx.coroutines.flow.toList
import java.util.UUID

/**
 * Turning `created_by` ids into names people can read.
 *
 * Every screen that shows attribution — the review queue, the user directory, a farmer's profile —
 * has the same problem and the same wrong answer available: resolve the name per row. On a page of
 * fifty farmers that is fifty queries, and it is the kind of N+1 that only shows up once the
 * directory has real data in it.
 *
 * `created_by` carries no foreign key (see the V52 backfill), so it holds ids of users who have
 * since been deleted. Those ids are simply absent from the returned map rather than an error: the
 * caller renders "Unknown", which is the honest answer and the same one a self-registration gets.
 */
private fun User.displayName(): String? =
    listOf(firstName, lastName).joinToString(" ").trim().ifBlank { null }

/** One user's display name, or null when there is no id or the account behind it is gone. */
suspend fun UserRepositoryPort.displayNameOf(id: UUID?): String? =
    id?.let { findById(it) }?.displayName()

/**
 * Display names for a page's worth of ids, in ONE query.
 *
 * Pass the raw `createdBy` column of every row; nulls and duplicates are handled here so callers do
 * not each reinvent the filtering. An empty input short-circuits rather than issuing a query with
 * an empty IN list.
 */
suspend fun UserRepositoryPort.displayNamesByIds(ids: Collection<UUID?>): Map<UUID, String> {
    val wanted = ids.filterNotNull().toSet()
    if (wanted.isEmpty()) return emptyMap()
    return findAllById(wanted).toList().mapNotNull { user ->
        val id = user.id ?: return@mapNotNull null
        user.displayName()?.let { id to it }
    }.toMap()
}

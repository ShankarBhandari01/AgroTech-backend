package com.farmerxential.agri.infra.scheduled

import io.r2dbc.spi.Connection
import io.r2dbc.spi.ConnectionFactory
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactive.awaitSingle
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono

/**
 * Runs a scheduled job on exactly one instance.
 *
 * Every `@Scheduled` method fires on every replica. Most of this application's jobs do not care —
 * they are `DELETE`/`UPDATE` by predicate, so a second pass is a no-op, and the outbox sweeper is
 * better off running everywhere because its `claim()` already hands each row to exactly one worker.
 * Two are not safe: MediaCleanupJob deletes the same file from shared storage twice, and
 * FieldRetentionJob issues concurrent partition DDL. Those are what this is for.
 *
 * ## Why the connection is held rather than borrowed twice
 *
 * `pg_try_advisory_lock` is SESSION scoped: it belongs to the connection that took it, and
 * `pg_advisory_unlock` only releases it on that same connection. Taking the lock through the shared
 * pool and releasing it through the pool again would almost always land on a different connection —
 * the unlock would return false, the lock would be held until that pooled connection happened to be
 * closed, and the job would then stop running on EVERY instance. So one connection is opened for
 * the job, held for its duration, and closed in a finally.
 *
 * The transaction-scoped variant (`pg_try_advisory_xact_lock`) avoids that, but it would require
 * the whole job body to run inside one transaction — and these jobs delete files from storage and
 * issue DDL, which is not work to hold a transaction open across.
 *
 * A job that loses the race is skipped, not queued: the next tick is minutes away and the work is
 * idempotent by then.
 */
@Component
class JobLock(private val connectionFactory: ConnectionFactory) {
    private val logger = LoggerFactory.getLogger(JobLock::class.java)

    /**
     * Runs [body] if this instance wins [name], otherwise returns having done nothing.
     *
     * [name] is hashed to the lock's key, so it must be stable across instances and releases —
     * `String.hashCode` is specified by the JDK, which is exactly the property needed here.
     */
    suspend fun runExclusively(name: String, body: suspend () -> Unit) {
        val key = name.hashCode().toLong()
        val connection = Mono.from(connectionFactory.create()).awaitSingle()
        try {
            if (!tryLock(connection, key)) {
                logger.debug("Job '{}' is running on another instance; skipping this tick", name)
                return
            }
            try {
                body()
            } finally {
                // Best effort: closing the connection below releases the lock anyway, so a failure
                // here costs nothing. Not letting it mask an exception from the body does matter.
                runCatching { unlock(connection, key) }
                    .onFailure { logger.warn("Could not release lock for '{}': {}", name, it.message) }
            }
        } finally {
            runCatching { Mono.from(connection.close()).awaitFirstOrNull() }
        }
    }

    private suspend fun tryLock(connection: Connection, key: Long): Boolean =
        Flux.from(
            connection.createStatement("SELECT pg_try_advisory_lock($1)").bind("$1", key).execute()
        )
            .flatMap { result -> result.map { row, _ -> row.get(0, Boolean::class.javaObjectType) } }
            .awaitFirstOrNull() == true

    private suspend fun unlock(connection: Connection, key: Long) {
        Flux.from(
            connection.createStatement("SELECT pg_advisory_unlock($1)").bind("$1", key).execute()
        )
            .flatMap { result -> result.map { row, _ -> row.get(0, Boolean::class.javaObjectType) } }
            .awaitFirstOrNull()
    }
}

package com.farmerxential.agri.users.idempotency

import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.users.idempotency.data.repository.IdempotencyKeyRepositoryAdapter
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The claim, against a real PostgreSQL.
 *
 * `INSERT … ON CONFLICT DO NOTHING` is the whole mechanism, and its two properties are the ones a
 * mock cannot have: the first caller wins, and the loser must be able to read what the winner
 * produced *without* the failed insert having aborted its transaction. A plain unique violation
 * would satisfy the first and destroy the second.
 */
class IdempotencyKeyRepositoryDatabaseTest {

    private val adapter by lazy { IdempotencyKeyRepositoryAdapter(MigrationTestSupport.r2dbcClient()) }

    private val tenant = UUID.randomUUID()
    private val actor = UUID.randomUUID()
    private val endpoint = "POST /admin-dashboard/users"

    @AfterEach
    fun cleanUp() = runBlocking<Unit> {
        MigrationTestSupport.r2dbcClient()
            .sql("DELETE FROM idempotency_keys WHERE tenant_id = :tenant")
            .bind("tenant", tenant)
            .fetch().rowsUpdated().block()
        Unit
    }

    @Test
    fun `the first claim wins and reports no incumbent`() = runBlocking<Unit> {
        val existing = adapter.claim(tenant, endpoint, "key-1", actor, "hash-a")

        assertThat(existing).isNull()
    }

    @Test
    fun `a second claim on the same key returns what the first one holds`() = runBlocking<Unit> {
        adapter.claim(tenant, endpoint, "key-2", actor, "hash-a")

        val existing = adapter.claim(tenant, endpoint, "key-2", actor, "hash-a")

        assertThat(existing).isNotNull
        assertThat(existing!!.requestHash).isEqualTo("hash-a")
        // Nothing recorded yet: the first attempt is still in flight, which is a different answer
        // from "here is the farmer it created".
        assertThat(existing.resultUserId).isNull()
    }

    @Test
    fun `a replay after completion carries the farmer the first attempt created`() = runBlocking<Unit> {
        val created = UUID.randomUUID()
        adapter.claim(tenant, endpoint, "key-3", actor, "hash-a")
        adapter.recordResult(tenant, endpoint, "key-3", created)

        val existing = adapter.claim(tenant, endpoint, "key-3", actor, "hash-a")

        assertThat(existing?.resultUserId).isEqualTo(created)
    }

    @Test
    fun `the same key at a different endpoint is a different request`() = runBlocking<Unit> {
        adapter.claim(tenant, endpoint, "key-4", actor, "hash-a")

        val elsewhere = adapter.claim(tenant, "POST /farmers/import", "key-4", actor, "hash-a")

        assertThat(elsewhere).isNull()
    }

    @Test
    fun `another tenant reusing the same key string is unaffected`() = runBlocking<Unit> {
        val otherTenant = UUID.randomUUID()
        adapter.claim(tenant, endpoint, "key-5", actor, "hash-a")
        try {
            val theirs = adapter.claim(otherTenant, endpoint, "key-5", actor, "hash-a")

            assertThat(theirs).isNull()
        } finally {
            MigrationTestSupport.r2dbcClient()
                .sql("DELETE FROM idempotency_keys WHERE tenant_id = :tenant")
                .bind("tenant", otherTenant)
                .fetch().rowsUpdated().block()
        }
    }

    @Test
    fun `the purge takes expired keys and leaves live ones`() = runBlocking<Unit> {
        adapter.claim(tenant, endpoint, "key-live", actor, "hash-a")
        adapter.claim(tenant, endpoint, "key-old", actor, "hash-a")
        MigrationTestSupport.r2dbcClient()
            .sql("UPDATE idempotency_keys SET expires_at = now() - interval '1 hour' WHERE idempotency_key = 'key-old'")
            .fetch().rowsUpdated().block()

        adapter.purgeExpired()

        assertThat(adapter.claim(tenant, endpoint, "key-live", actor, "hash-a")).isNotNull
        // Gone, so the key is claimable again — which is correct: a 24-hour-old retry is a new intent.
        assertThat(adapter.claim(tenant, endpoint, "key-old", actor, "hash-a")).isNull()
    }
}

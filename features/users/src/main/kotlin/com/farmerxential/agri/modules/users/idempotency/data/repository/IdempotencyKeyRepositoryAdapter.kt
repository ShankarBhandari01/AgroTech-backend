package com.farmerxential.agri.modules.users.idempotency.data.repository

import com.farmerxential.agri.modules.users.idempotency.domain.model.IdempotencyRecord
import com.farmerxential.agri.modules.users.idempotency.domain.port.IdempotencyKeyRepositoryPort
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Written against [DatabaseClient] rather than a `CoroutineCrudRepository`, because the key is
 * `(tenant_id, endpoint, idempotency_key)` and Spring Data R2DBC has no composite-id support. The
 * usual workaround — annotating one column `@Id` and never calling the CRUD methods — puts a claim
 * in the code that is not true of the table, and the next person to call `findById` gets a row that
 * is only sometimes the right one.
 */
// DatabaseClient, not @Query: idempotency_keys is keyed on (tenant_id, endpoint, idempotency_key),
// and Spring Data R2DBC has no composite @Id to build a repository from.
@Component
class IdempotencyKeyRepositoryAdapter(
    private val client: DatabaseClient
) : IdempotencyKeyRepositoryPort {

    override suspend fun claim(
        tenantId: UUID,
        endpoint: String,
        key: String,
        createdBy: UUID,
        requestHash: String
    ): IdempotencyRecord? {
        // ON CONFLICT DO NOTHING, never a caught unique violation: in Postgres a constraint violation
        // aborts the surrounding transaction, so the loser could not then read the winner's result —
        // and reading it is the whole reason the loser is here.
        val claimed = client.sql(
            """
            INSERT INTO idempotency_keys
                (tenant_id, endpoint, idempotency_key, created_by, request_hash)
            VALUES (:tenantId, :endpoint, :key, :createdBy, :requestHash)
            ON CONFLICT (tenant_id, endpoint, idempotency_key) DO NOTHING
            """
        )
            .bind("tenantId", tenantId)
            .bind("endpoint", endpoint)
            .bind("key", key)
            .bind("createdBy", createdBy)
            .bind("requestHash", requestHash)
            .fetch().rowsUpdated().awaitSingleOrNull() ?: 0L

        if (claimed > 0L) return null

        return client.sql(
            """
            SELECT request_hash, result_user_id FROM idempotency_keys
             WHERE tenant_id = :tenantId AND endpoint = :endpoint AND idempotency_key = :key
            """
        )
            .bind("tenantId", tenantId)
            .bind("endpoint", endpoint)
            .bind("key", key)
            .map { row, _ ->
                IdempotencyRecord(
                    requestHash = row.get("request_hash", String::class.java) ?: "",
                    resultUserId = row.get("result_user_id", UUID::class.java)
                )
            }
            .one()
            .awaitSingleOrNull()
    }

    override suspend fun recordResult(tenantId: UUID, endpoint: String, key: String, userId: UUID) {
        client.sql(
            """
            UPDATE idempotency_keys SET result_user_id = :userId
             WHERE tenant_id = :tenantId AND endpoint = :endpoint AND idempotency_key = :key
            """
        )
            .bind("userId", userId)
            .bind("tenantId", tenantId)
            .bind("endpoint", endpoint)
            .bind("key", key)
            .fetch().rowsUpdated().awaitSingleOrNull()
    }

    override suspend fun purgeExpired(): Long =
        client.sql("DELETE FROM idempotency_keys WHERE expires_at < now()")
            .fetch().rowsUpdated().awaitSingleOrNull() ?: 0L
}

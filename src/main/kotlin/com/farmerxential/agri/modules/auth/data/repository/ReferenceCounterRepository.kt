package com.farmerxential.agri.modules.auth.data.repository

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * Allocates the next per-(tenant, population) sequence with a single atomic upsert-returning
 * statement. The ON CONFLICT DO UPDATE takes a row lock, so concurrent registrations in the same
 * tenant/population get distinct numbers; the row is created on first use.
 */
@Repository
class ReferenceCounterRepository(
    private val client: DatabaseClient
) {
    suspend fun allocateNext(tenantId: UUID, population: String): Long =
        client.sql(
            """
            INSERT INTO reference_counters (tenant_id, population, last_seq)
            VALUES (:tenantId, :population, 1)
            ON CONFLICT (tenant_id, population)
            DO UPDATE SET last_seq = reference_counters.last_seq + 1
            RETURNING last_seq
            """.trimIndent()
        )
            .bind("tenantId", tenantId)
            .bind("population", population)
            .map { row -> (row.get("last_seq", java.lang.Long::class.java) as java.lang.Long).toLong() }
            .one()
            .awaitSingle()
}

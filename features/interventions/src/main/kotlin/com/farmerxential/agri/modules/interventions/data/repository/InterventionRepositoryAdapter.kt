package com.farmerxential.agri.modules.interventions.data.repository

import com.farmerxential.agri.modules.interventions.data.entity.InterventionEntity
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import io.r2dbc.spi.Readable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

// DatabaseClient, not @Query: the WHERE clause is assembled from the caller's filters, and a
// @Query is a constant string.
@Component
class InterventionRepositoryAdapter(
    private val repository: InterventionR2dbcRepository,
    private val client: DatabaseClient
) : InterventionRepositoryPort {

    override suspend fun save(intervention: Intervention): Intervention = repository.save(intervention.toEntity()).toDomain()

    override suspend fun findById(id: UUID, tenantId: UUID): Intervention? =
        repository.findByIdAndTenantId(id, tenantId)?.toDomain()

    override fun findAllForTenant(tenantId: UUID): Flow<Intervention> = repository.findAllForTenant(tenantId).map { it.toDomain() }

    /**
     * Shared with [count] so the total and the page can never disagree about what is being
     * filtered — the classic way a paginated list reports a number it does not show.
     */
    private fun whereClause(f: InterventionFilters): String = buildString {
        append(" WHERE i.tenant_id = :tenantId ")
        if (f.status != null) append(" AND i.status = :status ")
        if (!f.type.isNullOrBlank()) append(" AND i.type = :type ")
        if (f.workerId != null) append(" AND i.extension_worker_id = :workerId ")
        if (f.regionId != null) append(" AND i.region_id = :regionId ")
        if (f.from != null) append(" AND i.scheduled_date >= :from ")
        if (f.to != null) append(" AND i.scheduled_date <= :to ")
    }

    private fun bindFilters(spec: DatabaseClient.GenericExecuteSpec, tenantId: UUID, f: InterventionFilters) =
        spec.bind("tenantId", tenantId)
            .let { if (f.status != null) it.bind("status", f.status.wire) else it }
            .let { if (!f.type.isNullOrBlank()) it.bind("type", f.type.trim()) else it }
            .let { if (f.workerId != null) it.bind("workerId", f.workerId) else it }
            .let { if (f.regionId != null) it.bind("regionId", f.regionId) else it }
            .let { if (f.from != null) it.bind("from", f.from) else it }
            .let { if (f.to != null) it.bind("to", f.to) else it }

    override fun findPage(tenantId: UUID, filters: InterventionFilters, limit: Int, offset: Int): Flow<Intervention> {
        val sql = """
            SELECT i.* FROM interventions i
            ${whereClause(filters)}
            -- Unscheduled rows sort last rather than first: NULLS LAST keeps "no date yet" out of
            -- the way of the visits someone actually has to make. id breaks ties so the same page
            -- is the same page on every request.
            ORDER BY i.scheduled_date DESC NULLS LAST, i.created_at DESC, i.id
            LIMIT :limit OFFSET :offset
        """.trimIndent()

        return bindFilters(client.sql(sql), tenantId, filters)
            .bind("limit", limit)
            .bind("offset", offset)
            .map { row: Readable -> row.toIntervention() }
            .all()
            .asFlow()
    }

    override suspend fun count(tenantId: UUID, filters: InterventionFilters): Long {
        val sql = "SELECT COUNT(*) AS total FROM interventions i ${whereClause(filters)}"
        return bindFilters(client.sql(sql), tenantId, filters)
            .map { row -> (row.get("total") as Number).toLong() }
            .one()
            .awaitSingle()
    }

    // Readable, not Row: DatabaseClient's single-argument map overload is typed on
    // Function<in Readable, R>, so a Row-typed lambda matches neither overload.
    private fun Readable.toIntervention() = Intervention(
        id = get("id", UUID::class.java),
        tenantId = get("tenant_id", UUID::class.java),
        title = get("title", String::class.java) ?: "",
        regionId = get("region_id", UUID::class.java),
        extensionWorkerId = get("extension_worker_id", UUID::class.java),
        type = get("type", String::class.java) ?: "",
        status = get("status", String::class.java).toStatus(),
        scheduledDate = get("scheduled_date", LocalDate::class.java),
        notes = get("notes", String::class.java),
        outcome = get("outcome", String::class.java),
        createdAt = get("created_at", LocalDateTime::class.java) ?: LocalDateTime.now(),
        updatedAt = get("updated_at", LocalDateTime::class.java) ?: LocalDateTime.now()
    )

    private fun InterventionEntity.toDomain() = Intervention(
        id = id, tenantId = tenantId, title = title, regionId = regionId, extensionWorkerId = extensionWorkerId,
        type = type, status = status.toStatus(), scheduledDate = scheduledDate, notes = notes, outcome = outcome,
        createdAt = createdAt, updatedAt = updatedAt
    )

    private fun Intervention.toEntity() = InterventionEntity(
        id = id, tenantId = tenantId, title = title, regionId = regionId, extensionWorkerId = extensionWorkerId,
        type = type, status = status.wire, scheduledDate = scheduledDate, notes = notes, outcome = outcome,
        createdAt = createdAt, updatedAt = updatedAt
    )

    /**
     * V38 constrains the column to the four values, so this cannot fail on data written since. It
     * falls back rather than throwing because a single unreadable row must not take out the whole
     * list — the row is still worth showing, and PENDING is the status that claims nothing.
     */
    private fun String?.toStatus(): InterventionStatus =
        InterventionStatus.fromWire(this ?: "") ?: InterventionStatus.PENDING
}

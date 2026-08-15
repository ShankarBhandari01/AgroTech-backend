package com.farmerxential.agri.modules.field.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Tenant-wide shift reads for the admin management screen. Separate from
 * WorkerShiftR2dbcRepository because these join users for display names and aggregate for the
 * performance view — a CoroutineCrudRepository maps whole entities, and a name lookup per shift
 * would be an N+1 on a screen that lists a week of them.
 */
data class ShiftSummaryRow(
    val shiftId: UUID,
    val userId: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val startedAt: OffsetDateTime,
    val endedAt: OffsetDateTime?,
    val pointCount: Int,
    val autoClosed: Boolean,
    val lastLatitude: Double?,
    val lastLongitude: Double?
)

data class ShiftFilters(
    val since: OffsetDateTime,
    val until: OffsetDateTime,
    val openOnly: Boolean,
    /** Minimum shift duration in minutes — the "time spent" filter. */
    val minMinutes: Long?,
    /** Case-insensitive match on the worker's name or email. */
    val search: String?
)

@Repository
interface ShiftQueryRepository {
    /**
     * Pages over WORKERS, not shift rows. Paginating the rows would split one worker's shifts
     * across pages, which makes a per-worker total meaningless — the number a performance view
     * exists to show.
     */
    suspend fun countWorkers(tenantId: UUID, f: ShiftFilters): Long
    fun listShiftsForWorkerPage(tenantId: UUID, f: ShiftFilters, limit: Int, offset: Int): Flow<ShiftSummaryRow>
}

@Repository
class ShiftQueryRepositoryImpl(
    private val client: DatabaseClient
) : ShiftQueryRepository {

    /**
     * Shared predicate so the count and the page can never disagree about what is being filtered —
     * the classic way a paginated list ends up reporting a total it does not show.
     */
    private fun whereClause(f: ShiftFilters): String = buildString {
        append(" WHERE s.tenant_id = :tenantId AND s.started_at >= :since AND s.started_at < :until ")
        if (f.openOnly) append(" AND s.ended_at IS NULL ")
        if (f.minMinutes != null) {
            // COALESCE(ended_at, now()) so an open shift is measured to now; otherwise a live shift
            // would always fail a "longer than N minutes" filter.
            append(" AND EXTRACT(EPOCH FROM (COALESCE(s.ended_at, now()) - s.started_at)) / 60 >= :minMinutes ")
        }
        if (!f.search.isNullOrBlank()) {
            append(" AND (u.first_name ILIKE :search OR u.last_name ILIKE :search OR u.email ILIKE :search) ")
        }
    }

    private fun bindFilters(spec: org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec, tenantId: UUID, f: ShiftFilters) =
        spec.bind("tenantId", tenantId)
            .bind("since", f.since)
            .bind("until", f.until)
            .let { if (f.minMinutes != null) it.bind("minMinutes", f.minMinutes) else it }
            .let { if (!f.search.isNullOrBlank()) it.bind("search", "%${f.search.trim()}%") else it }

    override suspend fun countWorkers(tenantId: UUID, f: ShiftFilters): Long {
        val sql = """
            SELECT COUNT(DISTINCT s.user_id) AS total
              FROM worker_shifts s
              JOIN users u ON u.id = s.user_id
              ${whereClause(f)}
        """.trimIndent()
        return bindFilters(client.sql(sql), tenantId, f)
            .map { row -> (row.get("total") as Number).toLong() }
            .one()
            .awaitSingle()
    }

    override fun listShiftsForWorkerPage(
        tenantId: UUID,
        f: ShiftFilters,
        limit: Int,
        offset: Int
    ): Flow<ShiftSummaryRow> {
        // Two stages on purpose. `paged_workers` selects the page of WORKERS (ordered so anyone
        // currently on shift floats to the top), then the outer query returns every matching shift
        // for exactly those workers. One flat query with LIMIT would have cut a worker in half.
        val sql = """
            WITH paged_workers AS (
                SELECT s.user_id,
                       MAX(s.started_at) AS last_started,
                       BOOL_OR(s.ended_at IS NULL) AS has_open
                  FROM worker_shifts s
                  JOIN users u ON u.id = s.user_id
                  ${whereClause(f)}
                 GROUP BY s.user_id
                 ORDER BY has_open DESC, last_started DESC
                 LIMIT :limit OFFSET :offset
            )
            SELECT s.id, s.user_id, u.first_name, u.last_name, u.email,
                   s.started_at, s.ended_at, s.point_count, s.auto_closed,
                   last_fix.latitude  AS last_latitude,
                   last_fix.longitude AS last_longitude
              FROM worker_shifts s
              JOIN users u ON u.id = s.user_id
              JOIN paged_workers p ON p.user_id = s.user_id
              -- Where the shift finished. LATERAL keeps it to one indexed lookup per shift rather
              -- than a join over the whole partitioned location table.
              LEFT JOIN LATERAL (
                  SELECT wl.latitude, wl.longitude
                    FROM worker_locations wl
                   WHERE wl.shift_id = s.id
                   ORDER BY wl.recorded_at DESC
                   LIMIT 1
              ) AS last_fix ON true
              ${whereClause(f)}
             ORDER BY p.has_open DESC, p.last_started DESC, s.started_at DESC
        """.trimIndent()

        return bindFilters(client.sql(sql), tenantId, f)
            .bind("limit", limit)
            .bind("offset", offset)
            .map { row ->
                ShiftSummaryRow(
                    shiftId = row.get("id", UUID::class.java)!!,
                    userId = row.get("user_id", UUID::class.java)!!,
                    firstName = row.get("first_name", String::class.java) ?: "",
                    lastName = row.get("last_name", String::class.java) ?: "",
                    email = row.get("email", String::class.java),
                    startedAt = row.get("started_at", OffsetDateTime::class.java)!!,
                    endedAt = row.get("ended_at", OffsetDateTime::class.java),
                    // Read as Number rather than hard-casting — the driver's boxing is not something
                    // to assume (see ReferenceCounterRepository for that exact trap).
                    pointCount = (row.get("point_count") as? Number)?.toInt() ?: 0,
                    autoClosed = row.get("auto_closed", java.lang.Boolean::class.java)?.booleanValue() ?: false,
                    lastLatitude = (row.get("last_latitude") as? Number)?.toDouble(),
                    lastLongitude = (row.get("last_longitude") as? Number)?.toDouble()
                )
            }
            .all()
            .asFlow()
    }
}

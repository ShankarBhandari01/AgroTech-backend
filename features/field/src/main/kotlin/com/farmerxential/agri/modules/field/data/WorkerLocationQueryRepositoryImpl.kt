package com.farmerxential.agri.modules.field.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID
import com.farmerxential.agri.modules.field.domain.model.LocationRow

// DatabaseClient, not @Query: insertBatch builds a VALUES list whose length is the batch size, and
// a @Query is a constant string.
@Repository
class WorkerLocationQueryRepositoryImpl(
    private val client: DatabaseClient
) : WorkerLocationQueryRepository {

    /**
     * One multi-row INSERT per batch, not a row at a time: a device coming back from an offline
     * stretch uploads hundreds of fixes at once, and a round trip each would dominate the request.
     *
     * ON CONFLICT DO NOTHING against uq_worker_locations_user_time makes replay free — a client
     * that uploads, loses the ack and retries writes nothing the second time, which is the normal
     * case on bad connectivity rather than an edge case.
     */
    override suspend fun insertBatch(rows: List<LocationRow>): Int {
        if (rows.isEmpty()) return 0

        val values = rows.indices.joinToString(", ") { i ->
            "(:t$i, :u$i, :s$i, :la$i, :lo$i, :ac$i, :sp$i, :he$i, :ba$i, :re$i)"
        }
        var spec = client.sql(
            """
            INSERT INTO worker_locations
                (tenant_id, user_id, shift_id, latitude, longitude,
                 accuracy_m, speed_mps, heading_deg, battery_pct, recorded_at)
            VALUES $values
            ON CONFLICT (user_id, recorded_at) DO NOTHING
            """.trimIndent()
        )

        rows.forEachIndexed { i, r ->
            spec = spec.bind("t$i", r.tenantId).bind("u$i", r.userId).bind("s$i", r.shiftId)
                .bind("la$i", r.latitude).bind("lo$i", r.longitude)
                .bind("re$i", r.recordedAt)
            // Nullable columns need bindNull with an explicit type — R2DBC cannot infer the
            // parameter type from a Kotlin null, and an untyped null is rejected by the driver.
            spec = if (r.accuracyM != null) spec.bind("ac$i", r.accuracyM) else spec.bindNull("ac$i", Float::class.java)
            spec = if (r.speedMps != null) spec.bind("sp$i", r.speedMps) else spec.bindNull("sp$i", Float::class.java)
            spec = if (r.headingDeg != null) spec.bind("he$i", r.headingDeg) else spec.bindNull("he$i", Float::class.java)
            spec = if (r.batteryPct != null) spec.bind("ba$i", r.batteryPct) else spec.bindNull("ba$i", Short::class.java)
        }

        return spec.fetch().rowsUpdated().awaitSingle().toInt()
    }

    /**
     * The minimum is computed by Postgres against the generated `geog` column (V57), not by pulling
     * the trail across and folding it in Kotlin.
     *
     * ST_Distance on geography measures on the WGS84 spheroid; the haversine this replaced assumed
     * a sphere, which its own comment put at ~0.5% — metres here, and in the direction of more
     * accurate rather than less. The caller compares against a fraud threshold, so neither the old
     * nor the new figure is load-bearing to that precision.
     *
     * Longitude first: ST_MakePoint takes (x, y).
     */
    override suspend fun nearestFixDistanceMeters(
        tenantId: UUID,
        userId: UUID,
        from: OffsetDateTime,
        to: OffsetDateTime,
        lat: Double,
        lng: Double,
    ): Double? =
        client.sql(
            """
            SELECT m FROM (
                SELECT MIN(ST_Distance(geog, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)) AS m
                  FROM worker_locations
                 WHERE tenant_id = :tenantId AND user_id = :userId
                   AND recorded_at >= :from AND recorded_at < :to
            ) nearest
             WHERE m IS NOT NULL
            """.trimIndent()
        )
            .bind("tenantId", tenantId)
            .bind("userId", userId)
            .bind("from", from)
            .bind("to", to)
            .bind("lat", lat)
            .bind("lng", lng)
            // MIN over no rows yields a single NULL row, and Reactor cannot carry a null — hence
            // the outer WHERE, which turns "no fixes in the window" into no row at all.
            .map { row -> row.get("m", java.lang.Double::class.java)!! }
            .one()
            .awaitSingleOrNull()
            ?.toDouble()

    override fun findTrail(
        tenantId: UUID,
        userId: UUID,
        from: OffsetDateTime,
        to: OffsetDateTime
    ): Flow<LocationRow> =
        client.sql(
            """
            SELECT tenant_id, user_id, shift_id, latitude, longitude,
                   accuracy_m, speed_mps, heading_deg, battery_pct, recorded_at
              FROM worker_locations
             WHERE tenant_id = :tenantId AND user_id = :userId
               AND recorded_at >= :from AND recorded_at < :to
             ORDER BY recorded_at
            """.trimIndent()
        )
            .bind("tenantId", tenantId)
            .bind("userId", userId)
            .bind("from", from)
            .bind("to", to)
            .map { row ->
                LocationRow(
                    tenantId = row.get("tenant_id", UUID::class.java)!!,
                    userId = row.get("user_id", UUID::class.java)!!,
                    shiftId = row.get("shift_id", UUID::class.java)!!,
                    // Read as Number: the driver's boxing of float4/float8 is not something to
                    // hard-cast (see ReferenceCounterRepository for the same trap).
                    latitude = (row.get("latitude") as Number).toDouble(),
                    longitude = (row.get("longitude") as Number).toDouble(),
                    accuracyM = (row.get("accuracy_m") as? Number)?.toFloat(),
                    speedMps = (row.get("speed_mps") as? Number)?.toFloat(),
                    headingDeg = (row.get("heading_deg") as? Number)?.toFloat(),
                    batteryPct = (row.get("battery_pct") as? Number)?.toShort(),
                    recordedAt = row.get("recorded_at", OffsetDateTime::class.java)!!
                )
            }
            .all()
            .asFlow()
}

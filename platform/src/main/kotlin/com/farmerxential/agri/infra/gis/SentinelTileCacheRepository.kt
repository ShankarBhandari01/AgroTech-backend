package com.farmerxential.agri.infra.gis

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Component
import java.nio.ByteBuffer

/**
 * Postgres-backed cache for rendered Sentinel tiles (`sentinel_tile_cache`, migration V8). Uses
 * [DatabaseClient] directly rather than a Spring Data repository because the natural key is a
 * composite (z/x/y/layer/date_key) — awkward to express as an `@Id` entity, trivial as raw SQL.
 * The Postgres R2DBC driver represents BYTEA as [ByteBuffer], so tiles are read/written as such.
 */
@Component
class SentinelTileCacheRepository(
    private val db: DatabaseClient
) {
    suspend fun find(z: Int, x: Int, y: Int, layer: String, dateKey: String): ByteArray? =
        db.sql(
            "SELECT png FROM sentinel_tile_cache " +
                "WHERE z = :z AND x = :x AND y = :y AND layer = :layer AND date_key = :dateKey"
        )
            .bind("z", z).bind("x", x).bind("y", y).bind("layer", layer).bind("dateKey", dateKey)
            // png is BYTEA NOT NULL (V8), so a row that exists has bytes. A Mono cannot carry null
            // regardless — a cache miss is the absent row, which awaitSingleOrNull reports below.
            .map { row -> row.get("png", ByteBuffer::class.java)!!.toByteArray() }
            .one()
            .awaitSingleOrNull()

    suspend fun put(z: Int, x: Int, y: Int, layer: String, dateKey: String, png: ByteArray) {
        db.sql(
            "INSERT INTO sentinel_tile_cache (z, x, y, layer, date_key, png) " +
                "VALUES (:z, :x, :y, :layer, :dateKey, :png) " +
                "ON CONFLICT (z, x, y, layer, date_key) DO NOTHING"
        )
            .bind("z", z).bind("x", x).bind("y", y).bind("layer", layer).bind("dateKey", dateKey)
            .bind("png", ByteBuffer.wrap(png))
            .fetch()
            .rowsUpdated()
            .awaitSingle()
    }

    private fun ByteBuffer.toByteArray(): ByteArray = ByteArray(remaining()).also { get(it) }
}

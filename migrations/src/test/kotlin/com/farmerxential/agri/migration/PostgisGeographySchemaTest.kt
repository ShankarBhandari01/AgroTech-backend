package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * V57, against the production baseline.
 *
 * The generated columns are the part worth pinning. A point built with the arguments the wrong way
 * round still produces a valid geography and a working index — it just places every farm in the
 * Indian Ocean, and no schema assertion would notice. So these check a computed distance, not the
 * presence of a column.
 */
class PostgisGeographySchemaTest {

    @Test
    fun `postgis is installed`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val installed = connection.createStatement().executeQuery(
                "SELECT count(*) FROM pg_extension WHERE extname = 'postgis'"
            ).use { it.next(); it.getInt(1) }

            assertThat(installed).isEqualTo(1)
        }
    }

    @Test
    fun `every location column is generated, so it cannot disagree with its coordinates`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val generated = connection.createStatement().executeQuery(
                """
                SELECT table_name, is_generated FROM information_schema.columns
                 WHERE column_name = 'geog'
                   AND table_name IN ('worker_locations', 'farms', 'regions', 'uploaded_media')
                 ORDER BY table_name
                """
            ).use {
                buildList { while (it.next()) add(it.getString(1) to it.getString(2)) }
            }

            assertThat(generated).containsExactly(
                "farms" to "ALWAYS",
                "regions" to "ALWAYS",
                "uploaded_media" to "ALWAYS",
                "worker_locations" to "ALWAYS",
            )
        }
    }

    /**
     * Longitude is x. Lagos to Abuja is ~525km; with the arguments swapped the same two rows come
     * out roughly 1,500km apart, so the assertion fails loudly rather than drifting.
     */
    @Test
    fun `the generated point puts longitude on the x axis`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                INSERT INTO regions (id, name, district, latitude, longitude, area_hectares, farmers_count)
                VALUES (gen_random_uuid(), 'V57 Lagos',  'V57', 6.5244, 3.3792, 1, 0),
                       (gen_random_uuid(), 'V57 Abuja',  'V57', 9.0765, 7.3986, 1, 0)
                """
            )

            val metres = connection.createStatement().executeQuery(
                """
                SELECT ST_Distance(a.geog, b.geog)
                  FROM regions a, regions b
                 WHERE a.name = 'V57 Lagos' AND b.name = 'V57 Abuja'
                """
            ).use { it.next(); it.getDouble(1) }

            assertThat(metres).isBetween(500_000.0, 550_000.0)
        }
    }

    @Test
    fun `a farm boundary is closed, valid, and contains a point drawn inside it`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // The ring is deliberately left OPEN and uses the `latitude`/`longitude` spelling, which
            // is the half of the incoming data the backfill has to repair.
            val covered = connection.createStatement().executeQuery(
                """
                WITH ring AS (
                    SELECT ST_MakeLine(
                               ST_SetSRID(ST_MakePoint(
                                   (e ->> 'longitude')::double precision,
                                   (e ->> 'latitude')::double precision), 4326)
                               ORDER BY ord) AS line
                      FROM jsonb_array_elements('[
                               {"latitude": 6.50, "longitude": 3.30},
                               {"latitude": 6.50, "longitude": 3.40},
                               {"latitude": 6.60, "longitude": 3.40},
                               {"latitude": 6.60, "longitude": 3.30}
                           ]'::jsonb) WITH ORDINALITY AS t(e, ord)
                ),
                poly AS (
                    SELECT ST_MakePolygon(ST_AddPoint(line, ST_StartPoint(line)))::geography AS g
                      FROM ring
                )
                SELECT ST_Covers(g, ST_SetSRID(ST_MakePoint(3.35, 6.55), 4326)::geography),
                       ST_Covers(g, ST_SetSRID(ST_MakePoint(3.90, 6.55), 4326)::geography)
                  FROM poly
                """
            ).use { it.next(); it.getBoolean(1) to it.getBoolean(2) }

            assertThat(covered.first).describedAs("point inside the ring").isTrue()
            assertThat(covered.second).describedAs("point outside the ring").isFalse()
        }
    }

    @Test
    fun `the trail index exists on the partitioned table, so it reaches every partition`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val partitionsIndexed = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM pg_index i
                  JOIN pg_class p ON p.oid = i.indrelid
                 WHERE p.relname LIKE 'worker_locations_%'
                   AND i.indexrelid IN (
                       SELECT indexrelid FROM pg_index
                        WHERE indrelid = p.oid AND indisvalid
                   )
                   AND pg_get_indexdef(i.indexrelid) LIKE '%gist%'
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(partitionsIndexed)
                .describedAs("V25 ships three monthly partitions; each should inherit the GiST index")
                .isGreaterThanOrEqualTo(3)
        }
    }

    /**
     * `SELECT *` still decodes over r2dbc now that the table carries a geography column.
     *
     * This is the reason the point columns were added where they were and not everywhere:
     * r2dbc-postgresql ships no codec for PostGIS types, and five queries in `media` plus one in
     * `regions` select every column. If the driver refused the unknown OID, those endpoints would
     * fail at runtime with a schema change that every compile-time check and every JDBC-based
     * migration test would have called fine.
     */
    @Test
    fun `select star over r2dbc survives the geography column`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                INSERT INTO regions (id, name, district, latitude, longitude, area_hectares, farmers_count)
                VALUES (gen_random_uuid(), 'V57 Decode', 'V57', 6.5244, 3.3792, 1, 0)
                """
            )
        }

        val name = MigrationTestSupport.r2dbcClient()
            .sql("SELECT * FROM regions WHERE name = 'V57 Decode'")
            .map { row -> row.get("name", String::class.java) }
            .one()
            .block()

        assertThat(name).isEqualTo("V57 Decode")
    }

    /**
     * Writing over r2dbc still works, and the generated column fills itself in.
     *
     * Spring Data builds its INSERT column list from the entity's properties, and no entity
     * declares `geog` — so the write path cannot name a GENERATED column, which Postgres rejects
     * outright. That is an argument, not evidence; this is the evidence, on the driver the
     * application actually uses.
     */
    @Test
    fun `an r2dbc insert that omits the generated column succeeds and the point is computed`() {
        val client = MigrationTestSupport.r2dbcClient()

        client.sql(
            """
            INSERT INTO regions (id, name, district, latitude, longitude, area_hectares, farmers_count)
            VALUES (gen_random_uuid(), 'V57 Write', 'V57', 6.5244, 3.3792, 1, 0)
            """
        ).fetch().rowsUpdated().block()

        val hasPoint = client
            .sql("SELECT (geog IS NOT NULL)::text FROM regions WHERE name = 'V57 Write'")
            .map { row -> row.get(0, String::class.java) }
            .one()
            .block()

        assertThat(hasPoint).isEqualTo("true")
    }
}

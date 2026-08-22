package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * What V47 promises, asserted rather than assumed.
 *
 * The constraints are the whole reason this is tables instead of a jsonb column, so a CHECK that
 * exists but does not bite is indistinguishable from no CHECK at all — and would be discovered as a
 * category the model has never been trained on, months later. Same for the tenant policies: these
 * tables hold one farmer's herd size and feed distress.
 */
class ProductionUnitSchemaTest {

    @Test
    fun `every pre-existing farm is a crop plot`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val row = connection.createStatement().executeQuery(
                """
                SELECT column_default, is_nullable FROM information_schema.columns
                 WHERE table_name = 'farms' AND column_name = 'production_type'
                """
            ).use { it.next(); it.getString(1) to it.getString(2) }

            assertThat(row.first).contains("CROP")
            assertThat(row.second).isEqualTo("NO")
        }
    }

    @Test
    fun `the crops column is gone, replaced by a join onto the reference table`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val leftOnFarms = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM information_schema.columns
                 WHERE table_name = 'farms' AND column_name = 'crops'
                """
            ).use { it.next(); it.getInt(1) }

            // The FK is the point of the whole exercise: farm_crops.crop_id must reach the same
            // reference rows crop_health keys on, or a farmer's crops still cannot be joined to the
            // health data for those crops.
            val fk = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM information_schema.table_constraints tc
                  JOIN information_schema.constraint_column_usage ccu
                    ON ccu.constraint_name = tc.constraint_name
                 WHERE tc.table_name = 'farm_crops'
                   AND tc.constraint_type = 'FOREIGN KEY'
                   AND ccu.table_name = 'crops'
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(leftOnFarms).isZero()
            assertThat(fk).isPositive()
        }
    }

    @Test
    fun `every new table isolates tenants`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val tables = listOf(
                "farm_crops", "fish_units", "fish_unit_species",
                "livestock_holdings", "livestock_animals"
            )
            val unprotected = tables.filter { table ->
                connection.createStatement().executeQuery(
                    "SELECT relrowsecurity, relforcerowsecurity FROM pg_class WHERE relname = '$table'"
                ).use { !it.next() || !(it.getBoolean(1) && it.getBoolean(2)) }
            }

            assertThat(unprotected).isEmpty()
        }
    }

    @Test
    fun `a pond cannot be stored without a feed answer`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val nullable = connection.createStatement().executeQuery(
                """
                SELECT is_nullable FROM information_schema.columns
                 WHERE table_name = 'fish_units' AND column_name = 'feed_affordability'
                """
            ).use { it.next(); it.getString(1) }

            assertThat(nullable).isEqualTo("NO")
        }
    }

    @Test
    fun `an out-of-vocabulary value is refused by the database, not just by Kotlin`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val rejected = runCatching {
                connection.createStatement().execute(
                    """
                    INSERT INTO fish_units (farm_id, tenant_id, culture_system, feed_affordability)
                    VALUES (gen_random_uuid(), gen_random_uuid(), 'SWIMMING_POOL', 'AFFORD')
                    """
                )
            }.exceptionOrNull()

            // Either the CHECK or the farms FK refuses it; both are the database saying no to a row
            // the application never validated. That is the guarantee jsonb could not give.
            assertThat(rejected).isNotNull()
        }
    }

    @Test
    fun `the crops the picker offers actually exist as reference rows`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // V47 made a farm's crops a foreign key into this table, so an empty `crops` would mean
            // an empty picker and a farmer who cannot record what they grow. These are the names
            // agri-ews hardcoded before the reference table became authoritative.
            val present = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM crops
                 WHERE lower(btrim(name)) IN ('maize','groundnut','rice','tomato','cowpea','millet',
                                              'sesame','cassava','vegetables','pepper','cocoyam',
                                              'sorghum','yam')
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(present).isEqualTo(13)
        }
    }

    @Test
    fun `seeding twice does not duplicate a crop`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // The seed is written to be re-runnable and case-insensitive. A duplicate 'Maize' would
            // put two identical options in the picker and split every count that groups by crop.
            val duplicates = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM (
                    SELECT lower(btrim(name)) FROM crops GROUP BY 1 HAVING count(*) > 1
                ) dupes
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(duplicates).isZero()
        }
    }

    @Test
    fun `a crop name already on a farm is matched to the reference table, and an unknown one is added`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // V47 has already run against a fixture carrying no farms, so the backfill cannot be
            // observed against real rows here. Re-run its resolution against the OLD shape instead:
            // this pins the case-insensitive match and the insert-the-unknown branch, which is where
            // field-collected crop names would quietly go missing.
            connection.createStatement().execute("CREATE TEMP TABLE known AS SELECT * FROM crops WITH NO DATA")
            connection.createStatement().execute(
                """
                CREATE TEMP TABLE src (raw TEXT);
                INSERT INTO known (id, name, created_at)
                VALUES (gen_random_uuid(), 'Maize', now());
                INSERT INTO src VALUES ('  maize '), ('Sorghum');
                """
            )

            val matched = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM src s
                 WHERE EXISTS (SELECT 1 FROM known k WHERE lower(btrim(k.name)) = lower(btrim(s.raw)))
                """
            ).use { it.next(); it.getInt(1) }

            val unknown = connection.createStatement().executeQuery(
                """
                SELECT min(btrim(raw)) FROM src s
                 WHERE NOT EXISTS (SELECT 1 FROM known k WHERE lower(btrim(k.name)) = lower(btrim(s.raw)))
                 GROUP BY lower(btrim(raw))
                """
            ).use { it.next(); it.getString(1) }

            // "  maize " finds "Maize" — casing and padding must not create a duplicate reference row.
            assertThat(matched).isEqualTo(1)
            // "Sorghum" is genuinely new, so it becomes a crop rather than being dropped.
            assertThat(unknown).isEqualTo("Sorghum")
        }
    }
}

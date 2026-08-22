package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * V49: animal types become a catalogue that carries its own scoring weight.
 *
 * The privilege assertions are here because the migration tests connect as a SUPERUSER, which
 * bypasses both RLS and grants — so a table the application role cannot actually write to looks
 * perfectly healthy in every other test, and fails in production the first time an admin uses it.
 * That is exactly how V47 shipped `crops` with SELECT only after the CRUD endpoints were written.
 */
class AnimalTypeSchemaTest {

    private fun privileges(connection: java.sql.Connection, table: String): Set<String> =
        connection.createStatement().executeQuery(
            """
            SELECT privilege_type FROM information_schema.role_table_grants
             WHERE grantee = 'agri_app' AND table_name = '$table'
            """
        ).use { generateSequence { if (it.next()) it.getString(1) else null }.toSet() }

    @Test
    fun `the five seeded types each carry a weight`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val rows = connection.createStatement().executeQuery(
                "SELECT lower(name), tlu_factor FROM animal_types ORDER BY lower(name)"
            ).use {
                buildList { while (it.next()) add(it.getString(1) to it.getBigDecimal(2).toDouble()) }
            }

            assertThat(rows).containsExactly(
                "cattle" to 0.7, "goats" to 0.1, "pigs" to 0.2, "poultry" to 0.01, "rabbits" to 0.02
            )
        }
    }

    @Test
    fun `a weightless animal type cannot be created`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // A factor of zero would erase the animal from every roll-up without erroring — the
            // silent under-scoring this table exists to prevent.
            val rejected = runCatching {
                connection.createStatement().execute(
                    "INSERT INTO animal_types (name, tlu_factor) VALUES ('Ducks', 0)"
                )
            }.exceptionOrNull()

            assertThat(rejected).isNotNull()
        }
    }

    @Test
    fun `the same type cannot be added twice under different casing`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val rejected = runCatching {
                connection.createStatement().execute(
                    "INSERT INTO animal_types (name, tlu_factor) VALUES ('  goats ', 0.1)"
                )
            }.exceptionOrNull()

            // Two "goats" would split one farmer's herd across two types and halve it in the score.
            assertThat(rejected).isNotNull()
        }
    }

    @Test
    fun `livestock rows now point at the catalogue rather than a fixed string`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val oldColumn = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM information_schema.columns
                 WHERE table_name = 'livestock_animals' AND column_name = 'animal_type'
                """
            ).use { it.next(); it.getInt(1) }

            val fk = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM information_schema.table_constraints tc
                  JOIN information_schema.constraint_column_usage ccu
                    ON ccu.constraint_name = tc.constraint_name
                 WHERE tc.table_name = 'livestock_animals'
                   AND tc.constraint_type = 'FOREIGN KEY'
                   AND ccu.table_name = 'animal_types'
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(oldColumn).isZero()
            assertThat(fk).isPositive()
        }
    }

    @Test
    fun `the application role can actually manage the reference tables`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // Read-only grants on a table with create/delete endpoints is a production-only failure:
            // every test here runs as a superuser and would never see it.
            assertThat(privileges(connection, "animal_types"))
                .contains("SELECT", "INSERT", "UPDATE", "DELETE")
            assertThat(privileges(connection, "crops"))
                .contains("SELECT", "INSERT", "UPDATE", "DELETE")
        }
    }
}

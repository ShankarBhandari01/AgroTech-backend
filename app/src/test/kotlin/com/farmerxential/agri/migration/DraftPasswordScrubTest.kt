package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * V50's scrub, asserted against the shape a real draft holds.
 *
 * The migration itself has already run by the time a test gets a connection, and the baseline fixture
 * carries no drafts — so the statement is replayed here against rows built to look like the ones in
 * production. What is being pinned is the expression: `jsonb_set` with `create_if_missing = false`,
 * which must clear the password where one exists and leave every other payload untouched, including
 * ones that never had the key.
 */
class DraftPasswordScrubTest {

    /** The exact statement V50 runs. */
    private val scrub = """
        UPDATE drafts
           SET payload = jsonb_set(payload, '{person,password}', '""'::jsonb, false)
         WHERE payload -> 'person' ? 'password'
           AND payload #>> '{person,password}' <> ''
    """

    @Test
    fun `a stored password is cleared, and the rest of the draft survives`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                DROP TABLE IF EXISTS drafts;
                CREATE TEMP TABLE drafts (id int, payload jsonb);
                INSERT INTO drafts VALUES (1, '{
                    "person": {"firstName": "Musa", "password": "hunter2", "email": "m@example.com"},
                    "roles": ["FARMER"],
                    "farmer": {"farms": [{"state": "Bayelsa"}]}
                }'::jsonb);
                """
            )
            connection.createStatement().execute(scrub)

            val row = connection.createStatement().executeQuery(
                """
                SELECT payload #>> '{person,password}',
                       payload #>> '{person,firstName}',
                       payload #>> '{farmer,farms,0,state}'
                  FROM drafts WHERE id = 1
                """
            ).use { it.next(); Triple(it.getString(1), it.getString(2), it.getString(3)) }

            assertThat(row.first).isEmpty()
            // Everything the person actually typed has to come back when they resume.
            assertThat(row.second).isEqualTo("Musa")
            assertThat(row.third).isEqualTo("Bayelsa")
        }
    }

    @Test
    fun `a draft that never held a password does not gain the key`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                DROP TABLE IF EXISTS drafts;
                CREATE TEMP TABLE drafts (id int, payload jsonb);
                INSERT INTO drafts VALUES (1, '{"person": {"firstName": "Ada"}}'::jsonb);
                """
            )
            connection.createStatement().execute(scrub)

            val hasKey = connection.createStatement().executeQuery(
                "SELECT payload -> 'person' ? 'password' FROM drafts WHERE id = 1"
            ).use { it.next(); it.getBoolean(1) }

            // create_if_missing = false. Adding an empty password to every draft would be noise, and
            // would make the "does this draft carry a credential" question unanswerable by inspection.
            assertThat(hasKey).isFalse()
        }
    }

    @Test
    fun `re-running the scrub changes nothing`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                DROP TABLE IF EXISTS drafts;
                CREATE TEMP TABLE drafts (id int, payload jsonb);
                INSERT INTO drafts VALUES (1, '{"person": {"password": "hunter2"}}'::jsonb);
                """
            )
            connection.createStatement().execute(scrub)

            val secondPass = connection.createStatement().executeUpdate(scrub)

            // The WHERE clause excludes already-empty passwords, so a re-run touches no rows — which
            // is what keeps this from rewriting the whole table if it is ever replayed.
            assertThat(secondPass).isZero()
        }
    }
}

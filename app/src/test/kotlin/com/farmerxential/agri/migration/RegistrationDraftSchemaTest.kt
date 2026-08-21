package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The isolation guarantee, asserted rather than assumed. A policy that exists but does not bite is
 * indistinguishable from no policy at all until a tenant sees another tenant's half-entered farmer.
 */
class RegistrationDraftSchemaTest {

    @Test
    fun `the table exists with row level security enabled and forced`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val row = connection.createStatement().executeQuery(
                """
                SELECT relrowsecurity, relforcerowsecurity
                  FROM pg_class WHERE relname = 'registration_drafts'
                """
            ).use { it.next(); it.getBoolean(1) to it.getBoolean(2) }

            assertThat(row).isEqualTo(true to true)
        }
    }

    @Test
    fun `uploaded_media carries a nullable retain_until`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val result = connection.createStatement().executeQuery(
                """
                SELECT data_type, is_nullable FROM information_schema.columns
                 WHERE table_name = 'uploaded_media' AND column_name = 'retain_until'
                """
            ).use { if (it.next()) it.getString(1) to it.getString(2) else null }

            assertThat(result).isEqualTo("timestamp without time zone" to "YES")
        }
    }

    // The sweep predicate itself is asserted in UploadedMediaRepositoryDatabaseTest, through the
    // repository that owns it, rather than by re-issuing a copy of the SQL here.

    @Test
    fun `a draft is invisible to another tenant`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // SET ROLE agri_app is load-bearing, not tidiness. The test connects as the migration
            // user, which is normally a SUPERUSER, and a superuser bypasses every policy
            // unconditionally — the exact trap V31 was written to close. Without this line the
            // assertion below reads 1 row and the test fails while the policy is perfectly correct.
            // Becoming the non-superuser application role is what puts the policy in the path.
            connection.createStatement().execute("SET ROLE agri_app")
            try {
                connection.createStatement().execute(
                    "SELECT set_config('app.tenant_id', '11111111-1111-1111-1111-111111111111', false)"
                )
                connection.createStatement().execute(
                    """
                    INSERT INTO registration_drafts (id, tenant_id, created_by, payload, expires_at)
                    VALUES (gen_random_uuid(), '11111111-1111-1111-1111-111111111111',
                            '22222222-2222-2222-2222-222222222222', '{}'::jsonb, now() + interval '30 days')
                    """
                )
                connection.createStatement().execute(
                    "SELECT set_config('app.tenant_id', '33333333-3333-3333-3333-333333333333', false)"
                )
                val visible = connection.createStatement()
                    .executeQuery("SELECT count(*) FROM registration_drafts")
                    .use { it.next(); it.getInt(1) }

                assertThat(visible).isZero()
            } finally {
                connection.createStatement().execute("RESET ROLE")
            }
        }
    }
}

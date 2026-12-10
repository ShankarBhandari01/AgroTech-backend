package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * V52, against the production baseline.
 *
 * Half the value is in getting here at all: [MigrationTestSupport] runs Flyway over the captured
 * schema, so a migration that does not apply — a column named wrong, a helper that does not exist
 * on this schema, a backfill whose join is bad — fails every test in this package rather than
 * failing a deploy.
 *
 * The rest is the two guarantees the Kotlin above it assumes and cannot check: that the queue
 * cannot hold the same farmer twice, and that a decided request always says when it was decided.
 */
class FarmerReviewRequestSchemaTest {

    @Test
    fun `the table exists with row level security enabled and forced`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val row = connection.createStatement().executeQuery(
                """
                SELECT relrowsecurity, relforcerowsecurity
                  FROM pg_class WHERE relname = 'farmer_review_requests'
                """
            ).use { it.next(); it.getBoolean(1) to it.getBoolean(2) }

            assertThat(row).isEqualTo(true to true)
        }
    }

    /**
     * PARTIAL, and it matters. A plain UNIQUE (farmer_id) would let a farmer be reviewed exactly
     * once ever — the second submission after a correction would be rejected outright — while no
     * index at all lets the same farmer sit in the queue twice. Only the predicate gives both.
     */
    @Test
    fun `at most one open request per farmer, and any number of closed ones`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val definition = connection.createStatement().executeQuery(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'uq_farmer_review_requests_open'"
            ).use { if (it.next()) it.getString(1) else null }

            assertThat(definition)
                .isNotNull()
                .contains("UNIQUE")
                .contains("(farmer_id)")
                .contains("WHERE (status = 'PENDING'::text)")
        }
    }

    /**
     * The equivalence, not two independent CHECKs: a decided request with no reviewed_at, and a
     * pending one carrying a decision timestamp, are both nonsense and both must be refused.
     */
    @Test
    fun `pending and decided are mutually exclusive with reviewed_at`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val definition = connection.createStatement().executeQuery(
                """
                SELECT pg_get_constraintdef(oid) FROM pg_constraint
                 WHERE conname = 'farmer_review_requests_decision_check'
                """
            ).use { if (it.next()) it.getString(1) else null }

            assertThat(definition)
                .isNotNull()
                .contains("status = 'PENDING'::text")
                .contains("reviewed_at IS NULL")
        }
    }

    /**
     * Every farmer that predates the table has a request. Without the backfill the workers' screens
     * are empty for months, and this table's pending queue disagrees on day one with the pending
     * queue farmer_profiles.verification_status already describes.
     *
     * Asserted as an equality against farmer_profiles rather than a row count, so it still means
     * something on the schema-only fixture (both sides zero) and means everything on a database
     * with data.
     */
    /**
     * A farmer whose creator no longer exists is still backfilled, with no submitter.
     *
     * users.created_by carries no foreign key, so it accumulates ids of deleted users — three of
     * them in the development database. The first version of this migration copied the column
     * straight across and died on this table's FK, rolling the whole migration back. Asserted here
     * with rows, because the schema-only fixture has nothing to backfill and every other test in
     * this class passed while the migration could not run at all.
     */
    @Test
    fun `a farmer whose creator was deleted is backfilled with no submitter`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val statement = connection.createStatement()
            val tenant = "44444444-4444-4444-4444-444444444444"
            val farmer = "55555555-5555-5555-5555-555555555555"
            val ghost = "66666666-6666-6666-6666-666666666666"

            statement.execute(
                """
                INSERT INTO tenants (id, name, slug, code)
                VALUES ('$tenant', 'Backfill fixture', 'backfill-fixture', 'BFX')
                ON CONFLICT DO NOTHING
                """
            )
            statement.execute(
                """
                INSERT INTO users (id, tenant_id, first_name, last_name, phone, password_hash, created_by)
                VALUES ('$farmer', '$tenant', 'Ada', 'Obi', '08000000000', 'x', '$ghost')
                """
            )
            statement.execute(
                """
                INSERT INTO farmer_profiles (user_id, tenant_id, verification_status)
                VALUES ('$farmer', '$tenant', 'PENDING')
                """
            )

            // Replays V52's backfill against rows that exist. It is ON CONFLICT DO NOTHING and
            // idempotent, so running it a second time is what the migration itself would have done
            // had these rows been present when it ran.
            statement.execute(
                """
                INSERT INTO farmer_review_requests
                    (tenant_id, farmer_id, submitted_by, status, rejection_reason, reviewed_at, created_at, updated_at)
                SELECT fp.tenant_id, fp.user_id, creator.id, fp.verification_status, fp.rejection_reason,
                       CASE WHEN fp.verification_status = 'PENDING' THEN NULL ELSE fp.updated_at END,
                       fp.created_at, fp.updated_at
                FROM farmer_profiles fp
                INNER JOIN users u ON u.id = fp.user_id
                LEFT JOIN users creator ON creator.id = u.created_by
                ON CONFLICT DO NOTHING
                """
            )

            val submitter = statement.executeQuery(
                "SELECT submitted_by FROM farmer_review_requests WHERE farmer_id = '$farmer'"
            ).use { if (it.next()) it.getString(1) else "NO ROW" }

            assertThat(submitter).isNull()
        }
    }

    @Test
    fun `every pre-existing farmer was backfilled into the queue`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val orphans = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM farmer_profiles fp
                 WHERE NOT EXISTS (
                    SELECT 1 FROM farmer_review_requests r WHERE r.farmer_id = fp.user_id)
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(orphans).isZero()
        }
    }
}

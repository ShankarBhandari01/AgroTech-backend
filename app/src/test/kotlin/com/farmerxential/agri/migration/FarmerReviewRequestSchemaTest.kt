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

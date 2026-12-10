package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** V54, against the production baseline. */
class VerificationDocumentSchemaTest {

    @Test
    fun `uploaded_media carries a document type`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val type = connection.createStatement().executeQuery(
                """
                SELECT data_type, is_nullable FROM information_schema.columns
                 WHERE table_name = 'uploaded_media' AND column_name = 'document_type'
                """
            ).use { if (it.next()) it.getString(1) to it.getString(2) else null }

            // Nullable because every photograph is a row without one.
            assertThat(type).isEqualTo("text" to "YES")
        }
    }

    /**
     * Deliberately unconstrained, and asserted so that a later "tidy-up" adding a CHECK has to argue
     * with this test first. The accepted forms of ID grow whenever a market accepts another one, and
     * a constraint would mean a migration per document type — plus an outage for every row written
     * by a newer build than the database has seen.
     */
    @Test
    fun `document_type is not pinned by a CHECK constraint`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val constraints = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM pg_constraint
                 WHERE conrelid = 'uploaded_media'::regclass
                   AND contype = 'c'
                   AND pg_get_constraintdef(oid) LIKE '%document_type%'
                """
            ).use { it.next(); it.getInt(1) }

            assertThat(constraints).isZero()
        }
    }

    @Test
    fun `the reviewer's document lookup is indexed and covers documents only`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val definition = connection.createStatement().executeQuery(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_uploaded_media_documents'"
            ).use { if (it.next()) it.getString(1) else null }

            assertThat(definition)
                .isNotNull()
                .contains("entity_id")
                // Partial, so the photographs — the overwhelming majority of rows — stay out of it.
                .contains("VERIFICATION_DOCUMENT")
        }
    }
}

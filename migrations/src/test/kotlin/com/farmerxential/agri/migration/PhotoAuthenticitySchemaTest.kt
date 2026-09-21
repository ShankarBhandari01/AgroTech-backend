package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** V53, against the production baseline. */
class PhotoAuthenticitySchemaTest {

    @Test
    fun `uploaded_media carries the fingerprint and verdict columns`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val columns = connection.createStatement().executeQuery(
                """
                SELECT column_name, data_type FROM information_schema.columns
                 WHERE table_name = 'uploaded_media'
                   AND column_name IN ('sha256', 'phash', 'exif', 'entity_type', 'entity_id',
                                       'authenticity', 'authenticity_reasons')
                """
            ).use {
                buildMap { while (it.next()) put(it.getString(1), it.getString(2)) }
            }

            assertThat(columns).containsExactlyInAnyOrderEntriesOf(
                mapOf(
                    "sha256" to "bytea",
                    "phash" to "bigint",
                    "exif" to "jsonb",
                    "entity_type" to "text",
                    "entity_id" to "uuid",
                    "authenticity" to "text",
                    "authenticity_reasons" to "jsonb",
                )
            )
        }
    }

    /**
     * The verdict is read back into a Kotlin enum, so a value the enum cannot express must never
     * reach the column — the adapter drops what it cannot parse, and a dropped verdict reads as
     * "not checked", which is the one answer that is actively misleading.
     */
    @Test
    fun `only the three known verdicts are accepted`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val definition = connection.createStatement().executeQuery(
                """
                SELECT pg_get_constraintdef(oid) FROM pg_constraint
                 WHERE conname = 'uploaded_media_authenticity_check'
                """
            ).use { if (it.next()) it.getString(1) else null }

            assertThat(definition)
                .isNotNull()
                .contains("CLEAN")
                .contains("UNKNOWN")
                .contains("SUSPECT")
        }
    }

    /**
     * The exact-duplicate lookup is the only one of the two an index can serve, so if it is not
     * indexed the check degrades to a sequential scan of every photo in the deployment on every
     * promote — and does so silently, because the answer stays correct.
     */
    @Test
    fun `the exact-duplicate lookup is indexed`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val definition = connection.createStatement().executeQuery(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_uploaded_media_sha256'"
            ).use { if (it.next()) it.getString(1) else null }

            assertThat(definition)
                .isNotNull()
                .contains("tenant_id")
                .contains("sha256")
        }
    }
}

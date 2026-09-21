package com.farmerxential.agri.field

import com.farmerxential.agri.infra.scheduled.JobLock
import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.field.domain.port.WorkerShiftRepositoryPort
import com.farmerxential.agri.modules.field.scheduled.FieldRetentionJob
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Exercises the SQL in [FieldRetentionJob] that [FieldRetentionJobPartitionTest] cannot reach,
 * because it isn't a pure function: the RLS ALTERs, the `pg_inherits` lookup, and the DROP path.
 * Runs against the same migrated scratch database as `ActivityLogSchemaTest`, over r2dbc — the
 * shape the job itself is written against — via [MigrationTestSupport.r2dbcClient].
 */
class FieldRetentionJobDatabaseTest {

    private val suffix = DateTimeFormatter.ofPattern("yyyy_MM")

    private fun job() = FieldRetentionJob(
        client = MigrationTestSupport.r2dbcClient(),
        shiftRepository = mockk(relaxed = true),
        jobLock = mockk(relaxed = true),
    )

    private fun tableExists(table: String): Boolean =
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().executeQuery(
                "SELECT to_regclass('public.$table') IS NOT NULL",
            ).use { it.next(); it.getBoolean(1) }
        }

    /** Seeds a partition directly via JDBC — outside the job's normal offset-0..2 window, so the
     *  drop test can plant one that's already old without waiting for a real month to pass. */
    private fun seedPartition(parent: String, monthStart: LocalDate) {
        val table = "${parent}_${monthStart.format(suffix)}"
        val end = monthStart.plusMonths(1)
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                "CREATE TABLE IF NOT EXISTS $table PARTITION OF $parent FOR VALUES FROM ('$monthStart') TO ('$end')",
            )
        }
    }

    /** Drops [table] outright — used only for cleaning up a partition this test itself created, so
     *  a run leaves the shared scratch database exactly as it found it. */
    private fun dropPartition(table: String) {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute("DROP TABLE IF EXISTS $table")
        }
    }

    @Test
    fun `a partition created by the job has row security enabled and forced`() {
        val currentPartition = "user_activity_logs_" + suffix.format(LocalDate.now())

        // V43 already creates and secures the current month's partition as part of the migration
        // itself, so calling the job against an untouched fixture would prove nothing about the
        // job's own ALTER — CREATE TABLE IF NOT EXISTS would be a no-op and the RLS would already be
        // V43's doing, not the job's. Strip it back to the state a genuinely fresh partition is in —
        // via DISABLE/NO FORCE rather than DROP, so the table (and its agri_app ownership, which
        // other tests in this shared scratch database assert against) survives untouched.
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute("ALTER TABLE $currentPartition DISABLE ROW LEVEL SECURITY")
            connection.createStatement().execute("ALTER TABLE $currentPartition NO FORCE ROW LEVEL SECURITY")
        }

        runBlocking { job().ensureFuturePartitions("user_activity_logs") }

        MigrationTestSupport.withMigratedDatabase { connection ->
            val (enabled, forced) = connection.createStatement().executeQuery(
                "SELECT relrowsecurity, relforcerowsecurity FROM pg_class WHERE relname = '$currentPartition'",
            ).use { it.next(); it.getBoolean(1) to it.getBoolean(2) }

            assertThat(enabled).describedAs("relrowsecurity on %s", currentPartition).isTrue()
            assertThat(forced).describedAs("relforcerowsecurity on %s", currentPartition).isTrue()
        }
    }

    @Test
    fun `drop removes a partition entirely outside the window and spares one still partly inside`() {
        val parent = "user_activity_logs"
        val retentionDays = 90L
        // Same formula dropExpiredPartitions() uses internally, computed here so the two seeded
        // partitions land unambiguously on either side of it.
        val cutoff = LocalDate.now().minusDays(retentionDays).withDayOfMonth(1)

        val expiredMonth = cutoff.minusMonths(1) // entirely before cutoff -> must be dropped
        val survivingMonth = cutoff // starts exactly at cutoff -> must NOT be dropped
        val expiredTable = "${parent}_${expiredMonth.format(suffix)}"
        val survivingTable = "${parent}_${survivingMonth.format(suffix)}"

        seedPartition(parent, expiredMonth)
        seedPartition(parent, survivingMonth)
        try {
            assertThat(tableExists(expiredTable)).describedAs("seed of %s", expiredTable).isTrue()
            assertThat(tableExists(survivingTable)).describedAs("seed of %s", survivingTable).isTrue()

            runBlocking { job().dropExpiredPartitions(parent, retentionDays) }

            // The one that matters: getting this backwards deletes evidence early, silently.
            assertThat(tableExists(survivingTable)).describedAs("%s must survive", survivingTable).isTrue()
            assertThat(tableExists(expiredTable)).describedAs("%s must be dropped", expiredTable).isFalse()
        } finally {
            // Seeded (like everything this test creates) as the superuser connection, not agri_app —
            // left in place it would fail ActivityLogSchemaTest's "agri_app owns ... every partition"
            // for a completely unrelated reason. The job itself already drops expiredTable; this only
            // has to clean up survivingTable, but IF EXISTS makes it safe either way.
            dropPartition(survivingTable)
            dropPartition(expiredTable)
        }
    }
}

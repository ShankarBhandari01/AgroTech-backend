package com.farmerxential.agri.field

import com.farmerxential.agri.modules.field.scheduled.FieldRetentionJob
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate

/**
 * Plain-JUnit tests for the partition bookkeeping in [FieldRetentionJob]. No database: the naming
 * and drop-boundary logic are pure functions on the companion object, so they're asserted directly
 * rather than against Postgres.
 */
class FieldRetentionJobPartitionTest {

    @Test
    fun `sweeps both worker_locations and user_activity_logs`() {
        val parents = FieldRetentionJob.MANAGED_TABLES.map { it.parent }
        assertThat(parents).containsExactlyInAnyOrder("worker_locations", "user_activity_logs")
    }

    @Test
    fun `activity log retention is 90 days, tracked independently from worker_locations`() {
        assertThat(FieldRetentionJob.ACTIVITY_LOG_RETENTION_DAYS).isEqualTo(90L)
        assertThat(
            FieldRetentionJob.MANAGED_TABLES.single { it.parent == "user_activity_logs" }.retentionDays
        ).isEqualTo(FieldRetentionJob.ACTIVITY_LOG_RETENTION_DAYS)
    }

    @Test
    fun `a partition whose entire range is outside the window is expired`() {
        // Retention window starts 2026-05-01 (90 days back from 2026-08-17, truncated to month
        // start). A partition covering April 2026 ends 2026-05-01 — entirely before the cutoff.
        val cutoff = LocalDate.of(2026, 5, 1)

        assertThat(
            FieldRetentionJob.isExpiredPartition("worker_locations_2026_04", "worker_locations", cutoff)
        ).isTrue()
    }

    @Test
    fun `a partition still partly inside the window is not expired`() {
        val cutoff = LocalDate.of(2026, 5, 1)

        // May 2026 runs through 2026-06-01 — still inside the window, must not be dropped.
        assertThat(
            FieldRetentionJob.isExpiredPartition("worker_locations_2026_05", "worker_locations", cutoff)
        ).isFalse()

        // The current month, always the one being written to, must never be dropped.
        assertThat(
            FieldRetentionJob.isExpiredPartition("worker_locations_2026_08", "worker_locations", cutoff)
        ).isFalse()
    }

    @Test
    fun `partition names from the wrong parent are never selected`() {
        val cutoff = LocalDate.of(2026, 5, 1)

        // A name carrying a DIFFERENT parent's full prefix ("user_activity_logs_...") would fail to
        // parse under "worker_locations_" regardless of the startsWith guard — removePrefix leaves
        // the extra "user_activity_logs" text in place and the yyyy_MM_dd parse rejects it either
        // way, so that shape can't tell whether the guard is actually there.
        //
        // A name with NO prefix at all can: removePrefix is a no-op on a name that doesn't start
        // with "worker_locations_", so without the guard "2026_04" survives untouched, gets "_01"
        // appended, and parses cleanly as 2026-04-01 — silently adopting a table that was never a
        // child of this parent. The drop query already scopes by parent via pg_inherits before this
        // is ever called, so this is defense in depth — but it has to be a guard that fires, not
        // one that only coincides with an unrelated parse failure.
        assertThat(
            FieldRetentionJob.isExpiredPartition("2026_04", "worker_locations", cutoff)
        ).isFalse()
    }

    @Test
    fun `an unparseable partition name is left alone rather than guessed at`() {
        val cutoff = LocalDate.of(2026, 5, 1)

        assertThat(
            FieldRetentionJob.isExpiredPartition("worker_locations_default", "worker_locations", cutoff)
        ).isFalse()
    }
}

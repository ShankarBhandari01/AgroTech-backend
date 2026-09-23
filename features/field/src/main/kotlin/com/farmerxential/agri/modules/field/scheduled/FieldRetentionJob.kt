package com.farmerxential.agri.modules.field.scheduled

import kotlinx.coroutines.reactor.awaitSingleOrNull
import com.farmerxential.agri.core.security.TenantContext
import org.slf4j.LoggerFactory
import com.farmerxential.agri.infra.scheduled.JobLock
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Keeps every partitioned table in [MANAGED_TABLES] inside its agreed retention window, and keeps
 * future partitions in existence so ingest never fails. Currently `worker_locations` and
 * `user_activity_logs` — same shape, same reason, one sweep.
 *
 * Retention is a legal commitment, not a preference: it has to run on its own rather than sit in a
 * document as an intention. Dropping a whole partition is instant and reclaims the disk outright;
 * a DELETE over millions of rows would hold locks and leave the table bloated until a VACUUM FULL
 * that this single shared VM has no headroom for.
 *
 * Partition creation runs first and ahead of time, because an INSERT with no matching partition is
 * an ERROR — every worker's upload, or every audit write, in that month would fail rather than
 * degrade.
 */
// DatabaseClient, not @Query: this issues CREATE TABLE and DROP TABLE for monthly partitions,
// which is DDL against table names built at runtime — not something a repository can express.
@Component
class FieldRetentionJob(
    private val client: DatabaseClient,
    private val shiftRepository: com.farmerxential.agri.modules.field.domain.port.WorkerShiftRepositoryPort,
    private val jobLock: JobLock
) {
    private val logger = LoggerFactory.getLogger(FieldRetentionJob::class.java)
    private val suffix = DateTimeFormatter.ofPattern("yyyy_MM")

    /**
     * Hourly, not daily. A shift abandoned at 9am must not stay open until the small hours — the
     * partial unique index would block that worker starting their next shift, and they would read
     * as on duty all night on the Field Map.
     */
    @Scheduled(cron = "0 5 * * * *")
    fun closeAbandonedShifts() {
        kotlinx.coroutines.runBlocking {
            runCatching {
                TenantContext.withPlatformScope {
                    val cutoff = java.time.OffsetDateTime.now().minusHours(MAX_SHIFT_HOURS)
                    val closed = shiftRepository.closeAbandonedShifts(cutoff)
                    if (closed > 0) logger.info("Auto-closed $closed shift(s) open longer than $MAX_SHIFT_HOURS hours")
                }
            }.onFailure { logger.error("Abandoned-shift sweep failed: ${it.message}", it) }
        }
    }

    /** 03:30 daily — after the 02:15 database backup, so a dropped partition is already captured. */
    @Scheduled(cron = "0 30 3 * * *")
    fun run() {
        kotlinx.coroutines.runBlocking {
            // One instance only. Two replicas issuing CREATE/DROP PARTITION against the same table
            // at 03:30 is concurrent DDL, which deadlocks rather than degrades.
            jobLock.runExclusively(JOB_NAME) {
                runCatching { TenantContext.withPlatformScope { ensureFuturePartitions() } }
                    .onFailure { logger.error("Field partition creation failed: ${it.message}", it) }
                runCatching { TenantContext.withPlatformScope { dropExpiredPartitions() } }
                    .onFailure { logger.error("Field retention drop failed: ${it.message}", it) }
            }
        }
    }

    /** This month plus the next two, for every managed table, so a month boundary can never arrive
     *  without a home for it. Each table's failure is caught independently: worker_locations
     *  throwing must not stop user_activity_logs from getting its partition, or an audit write three
     *  months out fails with "no partition of relation found" and nothing about worker_locations
     *  ever explains why. */
    suspend fun ensureFuturePartitions() {
        for (managed in MANAGED_TABLES) {
            runCatching { ensureFuturePartitions(managed.parent) }
                .onFailure { logger.error("Field partition creation failed for ${managed.parent}: ${it.message}", it) }
        }
    }

    suspend fun ensureFuturePartitions(parent: String) {
        val firstOfThisMonth = LocalDate.now().withDayOfMonth(1)
        for (offset in 0..2) {
            val start = firstOfThisMonth.plusMonths(offset.toLong())
            val end = start.plusMonths(1)
            val table = "${parent}_${start.format(suffix)}"
            client.sql(
                """
                CREATE TABLE IF NOT EXISTS $table PARTITION OF $parent
                FOR VALUES FROM ('$start') TO ('$end')
                """.trimIndent()
            ).fetch().rowsUpdated().awaitSingleOrNull()

            // Verified directly against Postgres 17: CREATE TABLE ... PARTITION OF does not carry
            // the parent's relrowsecurity/relforcerowsecurity onto the new partition, even though the
            // parent's ENABLE + FORCE ROW LEVEL SECURITY were run before this partition existed. A
            // partition left without this is queryable directly (naming it instead of the parent)
            // with no tenant filter at all — a bypass, not a degraded one.
            //
            // Guarded rather than unconditional: offset 0 is the current month, the partition ingest
            // is actively writing to, every single night. ALTER TABLE ... ENABLE/FORCE ROW LEVEL
            // SECURITY takes an ACCESS EXCLUSIVE lock even when the table already has it set, so
            // running it unconditionally would mean real (if brief) lock contention against live
            // writes for no effect once the partition is already secured. Checked, not assumed.
            if (!isRowSecurityEnforced(table)) {
                client.sql("ALTER TABLE $table ENABLE ROW LEVEL SECURITY").fetch().rowsUpdated().awaitSingleOrNull()
                client.sql("ALTER TABLE $table FORCE ROW LEVEL SECURITY").fetch().rowsUpdated().awaitSingleOrNull()
            }
        }
    }

    /** True once [table] already has both row security enabled and forced — the steady-state case
     *  for every partition but a freshly created one, so the ALTERs above can be skipped entirely. */
    private suspend fun isRowSecurityEnforced(table: String): Boolean {
        return client.sql("SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE relname = :table")
            .bind("table", table)
            // A Mono cannot carry null, and an unreadable answer should mean "not enforced" so the
            // idempotent ALTERs below run anyway — never "enforced", which would skip them.
            .map { row -> row.get(0, Boolean::class.java) ?: false }
            .first()
            .awaitSingleOrNull() == true
    }

    /**
     * A partition is dropped only once its ENTIRE range is older than the window — never the one
     * still being written to, and never one holding a row that is still inside retention.
     */
    suspend fun dropExpiredPartitions() {
        for (managed in MANAGED_TABLES) {
            runCatching { dropExpiredPartitions(managed.parent, managed.retentionDays) }
                .onFailure { logger.error("Field retention drop failed for ${managed.parent}: ${it.message}", it) }
        }
    }

    suspend fun dropExpiredPartitions(parent: String, retentionDays: Long) {
        val cutoff = LocalDate.now().minusDays(retentionDays).withDayOfMonth(1)

        val stale = client.sql(
            """
            SELECT c.relname
              FROM pg_class c
              JOIN pg_inherits i ON i.inhrelid = c.oid
              JOIN pg_class p ON p.oid = i.inhparent
             WHERE p.relname = :parent
            """.trimIndent()
        ).bind("parent", parent)
            .map { row -> row.get("relname", String::class.java)!! }
            .all()
            .collectList()
            .awaitSingleOrNull()
            .orEmpty()
            .filter { name -> isExpiredPartition(name, parent, cutoff) }

        for (table in stale) {
            client.sql("DROP TABLE IF EXISTS $table").fetch().rowsUpdated().awaitSingleOrNull()
            logger.info("Retention: dropped $table (older than $retentionDays days)")
        }
    }

    /** One table this job manages, and how long a row in it may live. */
    data class ManagedPartitionedTable(val parent: String, val retentionDays: Long)

    companion object {
        /** Agreed retention for raw location history. Changing this is a privacy decision. */
        const val RETENTION_DAYS = 90L

        /** Agreed retention for the activity/audit log. Kept as its own constant, even though the
         *  value matches [RETENTION_DAYS] today, so changing one cannot silently change the other. */
        const val ACTIVITY_LOG_RETENTION_DAYS = 90L

        /** A real shift does not run longer than this; past it the device has stopped reporting
         *  and the worker has moved on without ending it. */
        const val MAX_SHIFT_HOURS = 16L

        /** Advisory-lock name. Stable across instances and releases, or the guard does nothing. */
        const val JOB_NAME = "field-partition-retention"

        /** Every RANGE-partitioned table this job sweeps, and the retention window for each.
         *  Partition naming is `<parent>_YYYY_MM` for all of them — see V25 and V43. */
        val MANAGED_TABLES = listOf(
            ManagedPartitionedTable("worker_locations", RETENTION_DAYS),
            ManagedPartitionedTable("user_activity_logs", ACTIVITY_LOG_RETENTION_DAYS)
        )

        /**
         * `<parent>_YYYY_MM` -> the first day of the month that partition covers, or null if [name]
         * doesn't have that shape for [parent]. Pure so the boundary logic below is testable without
         * a database. Anything unparseable is left alone by the caller: an unexpected table name is a
         * reason to stop, not to guess and DROP.
         */
        fun parsePartitionMonth(name: String, parent: String): LocalDate? {
            val prefix = "${parent}_"
            if (!name.startsWith(prefix)) return null
            return runCatching {
                LocalDate.parse(name.removePrefix(prefix) + "_01", DateTimeFormatter.ofPattern("yyyy_MM_dd"))
            }.getOrNull()
        }

        /**
         * True only once the partition's entire range — through the end of its month — falls before
         * [cutoff]. [cutoff] is already truncated to the first of its month by the caller.
         */
        fun isExpiredPartition(name: String, parent: String, cutoff: LocalDate): Boolean {
            val monthStart = parsePartitionMonth(name, parent) ?: return false
            return monthStart.plusMonths(1).isBefore(cutoff.plusDays(1))
        }
    }
}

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
 * Keeps `worker_locations` inside the agreed 90-day retention, and keeps future partitions in
 * existence so ingest never fails.
 *
 * Retention is a legal commitment, not a preference: it has to run on its own rather than sit in a
 * document as an intention. Dropping a whole partition is instant and reclaims the disk outright;
 * a DELETE over millions of rows would hold locks and leave the table bloated until a VACUUM FULL
 * that this single shared VM has no headroom for.
 *
 * Partition creation runs first and ahead of time, because an INSERT with no matching partition is
 * an ERROR — every worker's upload in that month would fail rather than degrade.
 */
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

    /** This month plus the next two, so a month boundary can never arrive without a home for it. */
    suspend fun ensureFuturePartitions() {
        val firstOfThisMonth = LocalDate.now().withDayOfMonth(1)
        for (offset in 0..2) {
            val start = firstOfThisMonth.plusMonths(offset.toLong())
            val end = start.plusMonths(1)
            val table = "worker_locations_${start.format(suffix)}"
            client.sql(
                """
                CREATE TABLE IF NOT EXISTS $table PARTITION OF worker_locations
                FOR VALUES FROM ('$start') TO ('$end')
                """.trimIndent()
            ).fetch().rowsUpdated().awaitSingleOrNull()
        }
    }

    /**
     * A partition is dropped only once its ENTIRE range is older than the window — never the one
     * still being written to, and never one holding a fix that is still inside 90 days.
     */
    suspend fun dropExpiredPartitions() {
        val cutoff = LocalDate.now().minusDays(RETENTION_DAYS).withDayOfMonth(1)

        val stale = client.sql(
            """
            SELECT c.relname
              FROM pg_class c
              JOIN pg_inherits i ON i.inhrelid = c.oid
              JOIN pg_class p ON p.oid = i.inhparent
             WHERE p.relname = 'worker_locations'
            """.trimIndent()
        ).map { row -> row.get("relname", String::class.java)!! }
            .all()
            .collectList()
            .awaitSingleOrNull()
            .orEmpty()
            .filter { name ->
                // worker_locations_YYYY_MM -> the month it covers. Anything unparseable is left
                // alone: an unexpected table name is a reason to stop, not to guess and DROP.
                val parsed = runCatching {
                    LocalDate.parse(name.removePrefix("worker_locations_") + "_01", DateTimeFormatter.ofPattern("yyyy_MM_dd"))
                }.getOrNull()
                parsed != null && parsed.plusMonths(1).isBefore(cutoff.plusDays(1))
            }

        for (table in stale) {
            client.sql("DROP TABLE IF EXISTS $table").fetch().rowsUpdated().awaitSingleOrNull()
            logger.info("Field retention: dropped $table (older than $RETENTION_DAYS days)")
        }
    }

    companion object {
        /** Agreed retention for raw location history. Changing this is a privacy decision. */
        const val RETENTION_DAYS = 90L

        /** A real shift does not run longer than this; past it the device has stopped reporting
         *  and the worker has moved on without ending it. */
        const val MAX_SHIFT_HOURS = 16L

        /** Advisory-lock name. Stable across instances and releases, or the guard does nothing. */
        const val JOB_NAME = "field-partition-retention"
    }
}

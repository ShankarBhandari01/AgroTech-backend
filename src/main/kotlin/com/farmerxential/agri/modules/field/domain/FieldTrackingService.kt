package com.farmerxential.agri.modules.field.domain

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.field.data.LocationRow
import com.farmerxential.agri.modules.field.data.WorkerLocationQueryRepository
import com.farmerxential.agri.modules.field.data.WorkerShiftEntity
import com.farmerxential.agri.modules.field.data.WorkerShiftR2dbcRepository
import com.farmerxential.agri.modules.field.dto.LocationFix
import com.farmerxential.agri.modules.field.dto.LivePosition
import com.farmerxential.agri.modules.field.dto.ShiftResponse
import com.farmerxential.agri.modules.field.dto.ShiftSummary
import com.farmerxential.agri.modules.field.dto.WorkerShiftGroup
import com.farmerxential.agri.modules.field.data.ShiftFilters
import com.farmerxential.agri.modules.field.data.ShiftSummaryRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.redisson.api.geo.GeoUnit
import org.redisson.api.RedissonClient
import org.redisson.api.geo.GeoSearchArgs
import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.OffsetDateTime
import java.util.UUID
import kotlin.math.abs

interface FieldTrackingService {
    suspend fun startShift(tenantIdStr: String, userId: UUID): ShiftResponse
    suspend fun endShift(tenantIdStr: String, userId: UUID): ShiftResponse
    suspend fun currentShift(userId: UUID): ShiftResponse?
    suspend fun ingest(tenantIdStr: String, userId: UUID, fixes: List<LocationFix>): Int
    suspend fun livePositions(tenantIdStr: String): List<LivePosition>

    /** Tenant-wide shift history grouped by worker, paged over workers, for the management screen. */
    suspend fun listShifts(
        tenantIdStr: String,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        openOnly: Boolean,
        minMinutes: Long?,
        search: String?,
        page: Int,
        limit: Int
    ): com.farmerxential.agri.core.dto.PagedResponse<WorkerShiftGroup>
    suspend fun trail(tenantIdStr: String, userId: UUID, from: OffsetDateTime, to: OffsetDateTime): List<LocationFix>
}

@Service
class FieldTrackingServiceImpl(
    private val shiftRepository: WorkerShiftR2dbcRepository,
    private val locationRepository: WorkerLocationQueryRepository,
    private val tenantResolver: TenantResolver,
    private val shiftQueryRepository: com.farmerxential.agri.modules.field.data.ShiftQueryRepository,
    private val redissonClient: RedissonClient
) : FieldTrackingService {

    private val logger = LoggerFactory.getLogger(FieldTrackingServiceImpl::class.java)

    // Redisson's sync API refuses to run on its own netty event-loop threads, and every request
    // arrives on one because RateLimitingWebFilter subscribes downstream inside a Redisson flatMap.
    // Same hazard, same fix as DeviceSessionService.
    private suspend fun <T> onRedisThread(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    override suspend fun startShift(tenantIdStr: String, userId: UUID): ShiftResponse {
        val tenantId = resolveTenant(tenantIdStr)

        // Idempotent: a client retrying through bad signal gets its existing shift back rather than
        // a duplicate-key error it would have to interpret.
        shiftRepository.findOpenByUserId(userId)?.let { return it.toResponse() }

        val shift = WorkerShiftEntity(
            shiftId = UUID.randomUUID(),
            tenantId = tenantId,
            userId = userId,
            startedAt = OffsetDateTime.now()
        ).apply { isNewRecord = true }

        return shiftRepository.save(shift).toResponse()
    }

    override suspend fun endShift(tenantIdStr: String, userId: UUID): ShiftResponse {
        resolveTenant(tenantIdStr)
        val open = shiftRepository.findOpenByUserId(userId)
            ?: throw IllegalArgumentException("No shift is currently open.")

        shiftRepository.closeShift(open.shiftId)

        // Drop the live marker immediately. Waiting for the TTL would leave someone who has clocked
        // off showing on the map for minutes, which is precisely the thing that erodes trust in it.
        onRedisThread {
            redissonClient.getGeo<String>(liveKey(open.tenantId)).remove(userId.toString())
            redissonClient.getMap<String, String>(liveMetaKey(open.tenantId)).remove(userId.toString())
        }

        return (shiftRepository.findById(open.shiftId) ?: open).toResponse()
    }

    override suspend fun currentShift(userId: UUID): ShiftResponse? =
        shiftRepository.findOpenByUserId(userId)?.toResponse()

    override suspend fun ingest(tenantIdStr: String, userId: UUID, fixes: List<LocationFix>): Int {
        val tenantId = resolveTenant(tenantIdStr)

        // No open shift means no consent to be tracked. Refusing here is what makes the shift
        // switch meaningful — otherwise a client bug (or a modified one) could stream location
        // off duty and nothing would notice.
        val shift = shiftRepository.findOpenByUserId(userId)
            ?: throw AccessDeniedException("Location can only be recorded during an open shift.")

        val now = OffsetDateTime.now()
        val accepted = fixes.filter { isPlausible(it, now) }
        if (accepted.size != fixes.size) {
            logger.warn("Discarded ${fixes.size - accepted.size} implausible fixes for user $userId")
        }
        if (accepted.isEmpty()) return 0

        val written = locationRepository.insertBatch(
            accepted.map { f ->
                LocationRow(
                    tenantId = tenantId,
                    userId = userId,
                    shiftId = shift.shiftId,
                    latitude = f.latitude,
                    longitude = f.longitude,
                    accuracyM = f.accuracyM,
                    speedMps = f.speedMps,
                    headingDeg = f.headingDeg,
                    batteryPct = f.batteryPct,
                    recordedAt = f.recordedAt
                )
            }
        )

        // Hot state gets only the NEWEST fix. A backfilled batch from an offline stretch must not
        // rewind the live map to where the worker was two hours ago.
        accepted.maxByOrNull { it.recordedAt }
            ?.takeIf { it.recordedAt.isAfter(now.minus(LIVE_TTL)) }
            ?.let { newest -> writeLive(tenantId, userId, newest) }

        return written
    }

    private suspend fun writeLive(tenantId: UUID, userId: UUID, fix: LocationFix) = onRedisThread {
        val member = userId.toString()
        redissonClient.getGeo<String>(liveKey(tenantId)).add(fix.longitude, fix.latitude, member)
        val meta = redissonClient.getMap<String, String>(liveMetaKey(tenantId))
        meta.put(
            member,
            listOf(
                fix.recordedAt.toString(),
                fix.accuracyM?.toString() ?: "",
                fix.batteryPct?.toString() ?: ""
            ).joinToString("|")
        )
        // The GEO set has no per-member TTL, so staleness is decided on read from the timestamp in
        // meta. Expiring the whole key bounds growth if a tenant goes quiet.
        redissonClient.getGeo<String>(liveKey(tenantId)).expire(LIVE_KEY_TTL)
        meta.expire(LIVE_KEY_TTL)
    }

    override suspend fun livePositions(tenantIdStr: String): List<LivePosition> {
        val tenantId = resolveTenant(tenantIdStr)
        val cutoff = OffsetDateTime.now().minus(LIVE_TTL)

        return onRedisThread {
            val geo = redissonClient.getGeo<String>(liveKey(tenantId))
            val meta = redissonClient.getMap<String, String>(liveMetaKey(tenantId))
            // Whole-world radius: "everyone in this tenant" is the query, and Redis has no
            // "list all members" for a geo set. Cheap at this cardinality.
            val positions = geo.search(GeoSearchArgs.from(0.0, 0.0).radius(20_100.0, GeoUnit.KILOMETERS))

            positions.mapNotNull { member ->
                val parts = meta[member]?.split("|") ?: return@mapNotNull null
                val recordedAt = runCatching { OffsetDateTime.parse(parts[0]) }.getOrNull()
                    ?: return@mapNotNull null
                // Stale marker: the worker's device stopped reporting. Drop it rather than show a
                // position that is quietly hours old.
                if (recordedAt.isBefore(cutoff)) return@mapNotNull null
                val point = geo.pos(member)[member] ?: return@mapNotNull null

                LivePosition(
                    userId = member,
                    latitude = point.latitude,
                    longitude = point.longitude,
                    accuracyM = parts.getOrNull(1)?.toFloatOrNull(),
                    batteryPct = parts.getOrNull(2)?.toShortOrNull(),
                    recordedAt = recordedAt.toString()
                )
            }
        }
    }

    override suspend fun listShifts(
        tenantIdStr: String,
        from: OffsetDateTime?,
        to: OffsetDateTime?,
        openOnly: Boolean,
        minMinutes: Long?,
        search: String?,
        page: Int,
        limit: Int
    ): com.farmerxential.agri.core.dto.PagedResponse<WorkerShiftGroup> {
        val tenantId = resolveTenant(tenantIdStr)
        val now = OffsetDateTime.now()

        // Default window is the last 7 days. Clamped to the 90-day retention because nothing older
        // exists — offering a wider range would return an empty result that reads as a bug.
        val until = to ?: now
        val since = (from ?: until.minusDays(7)).coerceAtLeast(now.minusDays(RETENTION_DAYS))
        require(!since.isAfter(until)) { "'from' must be before 'to'" }

        val safeLimit = limit.coerceIn(1, MAX_PAGE_SIZE)
        val safePage = page.coerceAtLeast(1)
        val filters = ShiftFilters(since, until, openOnly, minMinutes, search)

        val total = shiftQueryRepository.countWorkers(tenantId, filters)
        val rows = shiftQueryRepository
            .listShiftsForWorkerPage(tenantId, filters, safeLimit, (safePage - 1) * safeLimit)
            .toList()

        // Preserve the SQL ordering: LinkedHashMap keeps workers currently on shift at the top,
        // which a plain groupBy would scramble.
        val groups = LinkedHashMap<UUID, MutableList<ShiftSummaryRow>>()
        rows.forEach { groups.getOrPut(it.userId) { mutableListOf() }.add(it) }

        val data = groups.map { (userId, shifts) ->
            val first = shifts.first()
            val summaries = shifts.map { r ->
                val end = r.endedAt ?: now
                ShiftSummary(
                    shiftId = r.shiftId.toString(),
                    startedAt = r.startedAt.toString(),
                    endedAt = r.endedAt?.toString(),
                    open = r.endedAt == null,
                    // An open shift measures to NOW; otherwise every live shift reports zero, which
                    // is the opposite of what a performance view needs.
                    durationMinutes = Duration.between(r.startedAt, end).toMinutes(),
                    pointCount = r.pointCount,
                    autoClosed = r.autoClosed,
                    lastLatitude = r.lastLatitude,
                    lastLongitude = r.lastLongitude
                )
            }
            WorkerShiftGroup(
                userId = userId.toString(),
                name = listOf(first.firstName, first.lastName).filter { it.isNotBlank() }.joinToString(" ")
                    .ifBlank { first.email ?: userId.toString().take(8) },
                email = first.email,
                shiftCount = summaries.size,
                totalMinutes = summaries.sumOf { it.durationMinutes },
                totalPoints = summaries.sumOf { it.pointCount },
                onShiftNow = summaries.any { it.open },
                autoClosedCount = summaries.count { it.autoClosed },
                lastStartedAt = summaries.maxOf { it.startedAt },
                shifts = summaries
            )
        }

        return com.farmerxential.agri.core.dto.PagedResponse(data, safePage, safeLimit, total)
    }

    override suspend fun trail(
        tenantIdStr: String,
        userId: UUID,
        from: OffsetDateTime,
        to: OffsetDateTime
    ): List<LocationFix> {
        val tenantId = resolveTenant(tenantIdStr)
        return locationRepository.findTrail(tenantId, userId, from, to).toList().map {
            LocationFix(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyM = it.accuracyM,
                speedMps = it.speedMps,
                headingDeg = it.headingDeg,
                batteryPct = it.batteryPct,
                recordedAt = it.recordedAt
            )
        }
    }

    /**
     * Cheap sanity filter. A phone with a bad clock or a spoofed fix should not poison the trail,
     * and a future timestamp would land in a partition that does not exist yet and fail the whole
     * batch for everyone in it.
     */
    private fun isPlausible(fix: LocationFix, now: OffsetDateTime): Boolean {
        if (abs(fix.latitude) > 90.0 || abs(fix.longitude) > 180.0) return false
        if (fix.latitude == 0.0 && fix.longitude == 0.0) return false // null island: a failed fix
        if (fix.recordedAt.isAfter(now.plusMinutes(5))) return false // clock skew tolerance
        if (fix.recordedAt.isBefore(now.minusDays(MAX_BACKFILL_DAYS))) return false
        if (fix.accuracyM != null && fix.accuracyM > MAX_ACCURACY_M) return false
        return true
    }

    private suspend fun resolveTenant(tenantIdStr: String): UUID =
        tenantResolver.resolve(tenantIdStr) ?: throw IllegalArgumentException("Unknown tenant")

    private fun WorkerShiftEntity.toResponse() = ShiftResponse(
        id = shiftId.toString(),
        startedAt = startedAt.toString(),
        endedAt = endedAt?.toString(),
        pointCount = pointCount,
        open = endedAt == null
    )

    private fun liveKey(tenantId: UUID) = "field:live:$tenantId"
    private fun liveMetaKey(tenantId: UUID) = "field:live:meta:$tenantId"

    companion object {
        /** A position older than this is not "live" and is hidden from the map. */
        private val LIVE_TTL: Duration = Duration.ofMinutes(5)
        private val LIVE_KEY_TTL: Duration = Duration.ofHours(12)

        /** Offline buffers are expected; a fix older than this is junk, not a late upload. */
        private const val MAX_BACKFILL_DAYS = 7L

        /** A 1 km-accuracy fix is a cell-tower guess, not a GPS position — it would draw a trail
         *  through places the worker never went. */
        private const val MAX_ACCURACY_M = 1000f

        /** Bounds the management screen. 90 days is the retention window; nothing older exists. */
        private const val RETENTION_DAYS = 90L

        /** Workers per page. Each carries all their shifts for the window, so this is not tiny. */
        private const val MAX_PAGE_SIZE = 100
    }
}

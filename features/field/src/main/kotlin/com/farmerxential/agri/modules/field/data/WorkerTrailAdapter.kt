package com.farmerxential.agri.modules.field.data

import com.farmerxential.agri.contracts.field.WorkerTrail
import com.farmerxential.agri.core.utils.GeoUtils
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * [WorkerTrail] over the tracking data the field module already collects.
 *
 * In `data` rather than `domain` because it is an adapter onto a repository — the same placement
 * every other port implementation in this module has.
 */
@Component
class WorkerTrailAdapter(
    private val locations: WorkerLocationQueryRepository
) : WorkerTrail {

    override suspend fun nearestFixDistanceMeters(
        tenantId: UUID,
        userId: UUID,
        lat: Double,
        lng: Double,
        at: LocalDateTime,
        window: Duration
    ): Double? {
        // UTC, matching how the ingest side stores recorded_at. EXIF timestamps carry no zone —
        // DATETIME_ORIGINAL is a local wall clock — so this comparison is only ever as good as the
        // window is wide, which is why the window is the caller's to choose and is measured in
        // hours rather than minutes.
        val from = at.minus(window).atOffset(ZoneOffset.UTC)
        val to = at.plus(window).atOffset(ZoneOffset.UTC)

        // recorded_at is the DEVICE clock, deliberately (see V25): a phone syncing a buffered queue
        // after hours offline lands its points at the time they were taken. That is exactly the
        // column this comparison wants — received_at would put an offline worker's whole day at
        // whatever moment they found signal.
        return locations.findTrail(tenantId, userId, from, to)
            .toList()
            .minOfOrNull { GeoUtils.distanceMeters(lat, lng, it.latitude, it.longitude) }
    }
}

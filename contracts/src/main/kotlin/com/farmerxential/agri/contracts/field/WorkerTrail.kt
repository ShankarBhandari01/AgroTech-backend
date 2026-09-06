package com.farmerxential.agri.contracts.field

import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID

/**
 * Where a field worker's phone actually was.
 *
 * Lives in `contracts` rather than being an import of the field module, for the reason recorded in
 * ArchitectureRulesTest: the media feature needs one number out of field tracking, and a direct
 * edge would be a feature depending on another feature's `data` package. `a -> contracts <- b` is
 * the shape the auth/audit and users/machinelearning cycles were fixed into.
 *
 * Returns a distance rather than the trail itself so no coordinate type has to be shared, and so
 * the caller cannot accidentally reimplement the "closest fix" reduction three different ways.
 */
interface WorkerTrail {

    /**
     * How far [userId]'s nearest recorded position was from ([lat], [lng]) around [at], in metres.
     *
     * Null means UNKNOWN, and unknown is the common case: the worker was off shift, the phone had
     * no signal, or the fixes have aged out of the 90-day retention window. A caller must not read
     * null as "nowhere near" — absence of tracking is not evidence of absence from the field.
     *
     * @param window how far either side of [at] to look. Widen it and a slow phone still matches;
     *               narrow it and a genuine gap in reporting reads as a mismatch.
     */
    suspend fun nearestFixDistanceMeters(
        tenantId: UUID,
        userId: UUID,
        lat: Double,
        lng: Double,
        at: LocalDateTime,
        window: Duration
    ): Double?
}

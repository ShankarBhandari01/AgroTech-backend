package com.farmerxential.agri.contracts.farmer

import java.util.UUID

/**
 * The farmer profile as the prediction pipeline needs it: confirm the subject exists, then write
 * the score back.
 *
 * Both methods take an id that may be either a profile id or the person's user id, because the
 * caller genuinely does not know which it holds — the job row carries whichever was queued.
 */
interface FarmerRiskProfile {
    /** The farmer's user id, or null when no profile matches by either id. */
    suspend fun resolveFarmerUserId(farmerOrUserId: UUID): UUID?

    /** Stores a freshly computed vulnerability score. False when no profile matched and nothing was written. */
    suspend fun recordVulnerabilityScore(farmerOrUserId: UUID, score: Double): Boolean
}

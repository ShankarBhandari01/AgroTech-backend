package com.farmerxential.agri.contracts.prediction

import java.util.UUID

/**
 * Ask for a farmer's vulnerability prediction to be computed.
 *
 * Exists because the machinelearning module reads farmer profiles, so anything that both writes a
 * farmer and asks for their prediction would close a cycle with it. This is the one method
 * registration needs out of `PredictionService`'s five, and it is best-effort at every call site:
 * a farmer who did not get queued is still a registered farmer.
 *
 * @return the queued job id.
 */
interface FarmerPredictionQueue {
    suspend fun enqueueFarmerPrediction(tenantId: String, farmerId: UUID): String
}

package com.farmerxential.agri.contracts.prediction

import java.util.UUID

/**
 * Ask for a farmer's vulnerability prediction. The one method registration needs of
 * PredictionService's five, and best-effort at every call site.
 *
 * @return the queued job id.
 */
interface FarmerPredictionQueue {
    suspend fun enqueueFarmerPrediction(tenantId: String, farmerId: UUID): String
}

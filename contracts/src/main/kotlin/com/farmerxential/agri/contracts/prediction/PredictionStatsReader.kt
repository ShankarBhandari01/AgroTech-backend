package com.farmerxential.agri.contracts.prediction

import java.util.UUID

/** Aggregate prediction figures for a tenant's dashboard. */
interface PredictionStatsReader {
    /** Mean confidence across the tenant's predictions, or null when it has none. */
    suspend fun averageConfidenceByTenant(tenantId: UUID): Double?
}

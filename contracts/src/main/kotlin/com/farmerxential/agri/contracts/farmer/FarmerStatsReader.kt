package com.farmerxential.agri.contracts.farmer

import java.util.UUID

/** Farmer head-counts for reporting surfaces. */
interface FarmerStatsReader {
    suspend fun countByTenantId(tenantId: UUID): Long

    /** Farmers whose vulnerability score is at or above [threshold]. */
    suspend fun countHighRiskByTenant(tenantId: UUID, threshold: Double): Long

    /** How many farmers each person registered, keyed by creator. Absent means none — never zero. */
    suspend fun countFarmersByCreator(tenantId: UUID): Map<UUID, Long>
}

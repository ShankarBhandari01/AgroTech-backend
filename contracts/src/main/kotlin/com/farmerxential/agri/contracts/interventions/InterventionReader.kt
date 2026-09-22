package com.farmerxential.agri.contracts.interventions

import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** Read-only intervention feed. Creating and updating stay in `interventions`. */
interface InterventionReader {
    fun findAllForTenant(tenantId: UUID): Flow<InterventionBrief>
}

package com.farmerxential.agri.contracts.alerts

import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** Read-only alert feeds for reporting surfaces. Raising and resolving stay in `alerts`. */
interface AlertReader {
    fun findActiveForTenant(tenantId: UUID): Flow<AlertBrief>
    fun findAllForTenant(tenantId: UUID): Flow<AlertBrief>
}

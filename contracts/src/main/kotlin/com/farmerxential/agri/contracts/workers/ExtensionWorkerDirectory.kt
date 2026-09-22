package com.farmerxential.agri.contracts.workers

import java.util.UUID

/** Read-only extension-worker lookups for features that only report on them. */
interface ExtensionWorkerDirectory {
    suspend fun findAllByTenantId(tenantId: UUID): List<ExtensionWorkerBrief>

    /** The specialty ids held by one worker. */
    suspend fun findSpecialtyIdsForWorker(workerId: UUID): List<UUID>
}

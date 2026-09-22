package com.farmerxential.agri.modules.users.extensionagents.data.repository

import com.farmerxential.agri.contracts.workers.ExtensionWorkerBrief
import com.farmerxential.agri.contracts.workers.ExtensionWorkerDirectory
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ExtensionWorkerDirectoryAdapter(
    private val workers: ExtensionWorkerRepositoryPort,
) : ExtensionWorkerDirectory {

    // Rows with no id are dropped: the id is what every caller keys and looks specialties up by.
    override suspend fun findAllByTenantId(tenantId: UUID): List<ExtensionWorkerBrief> =
        workers.findAllByTenantId(tenantId).toList().mapNotNull { w ->
            w.id?.let { ExtensionWorkerBrief(it, w.userId, w.regionId, w.activeCases) }
        }

    override suspend fun findSpecialtyIdsForWorker(workerId: UUID): List<UUID> =
        workers.findSpecialtyIdsForWorker(workerId).toList()
}

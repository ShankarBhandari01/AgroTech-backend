package com.farmerxential.agri.modules.interventions.data.repository

import com.farmerxential.agri.contracts.interventions.InterventionBrief
import com.farmerxential.agri.contracts.interventions.InterventionReader
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class InterventionReaderAdapter(private val interventions: InterventionRepositoryPort) : InterventionReader {
    override fun findAllForTenant(tenantId: UUID): Flow<InterventionBrief> =
        interventions.findAllForTenant(tenantId).map {
            InterventionBrief(
                it.id, it.title, it.regionId, it.extensionWorkerId, it.type,
                it.status.wire, it.scheduledDate, it.notes, it.outcome, it.createdAt,
            )
        }
}

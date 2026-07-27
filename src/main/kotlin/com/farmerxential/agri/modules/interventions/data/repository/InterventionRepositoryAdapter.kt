package com.farmerxential.agri.modules.interventions.data.repository

import com.farmerxential.agri.modules.interventions.data.entity.InterventionEntity
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class InterventionRepositoryAdapter(
    private val repository: InterventionR2dbcRepository
) : InterventionRepositoryPort {

    override suspend fun save(intervention: Intervention): Intervention = repository.save(intervention.toEntity()).toDomain()

    override fun findAllForTenant(tenantId: UUID): Flow<Intervention> = repository.findAllForTenant(tenantId).map { it.toDomain() }

    private fun InterventionEntity.toDomain() = Intervention(
        id = id, tenantId = tenantId, title = title, regionId = regionId, extensionWorkerId = extensionWorkerId,
        type = type, status = status, scheduledDate = scheduledDate, notes = notes, outcome = outcome,
        createdAt = createdAt, updatedAt = updatedAt
    )

    private fun Intervention.toEntity() = InterventionEntity(
        id = id, tenantId = tenantId, title = title, regionId = regionId, extensionWorkerId = extensionWorkerId,
        type = type, status = status, scheduledDate = scheduledDate, notes = notes, outcome = outcome,
        createdAt = createdAt, updatedAt = updatedAt
    )
}

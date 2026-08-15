package com.farmerxential.agri.modules.interventions.domain.port

import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface InterventionRepositoryPort {
    suspend fun save(intervention: Intervention): Intervention
    fun findAllForTenant(tenantId: UUID): Flow<Intervention>
}

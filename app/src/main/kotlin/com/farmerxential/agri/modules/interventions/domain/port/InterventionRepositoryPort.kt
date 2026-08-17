package com.farmerxential.agri.modules.interventions.domain.port

import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface InterventionRepositoryPort {
    /** Insert when [Intervention.id] is null, update otherwise. */
    suspend fun save(intervention: Intervention): Intervention

    /** Tenant is a parameter, not an assumption: RLS is the floor, not the only check. */
    suspend fun findById(id: UUID, tenantId: UUID): Intervention?

    fun findAllForTenant(tenantId: UUID): Flow<Intervention>

    fun findPage(tenantId: UUID, filters: InterventionFilters, limit: Int, offset: Int): Flow<Intervention>

    suspend fun count(tenantId: UUID, filters: InterventionFilters): Long
}

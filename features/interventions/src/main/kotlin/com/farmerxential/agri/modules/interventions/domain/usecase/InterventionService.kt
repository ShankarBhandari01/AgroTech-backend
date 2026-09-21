package com.farmerxential.agri.modules.interventions.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionRequest
import java.util.UUID

/**
 * Returns domain models, not response DTOs, so the dashboard module can keep serving its own
 * older shape from the same create path instead of a second copy of it.
 */
interface InterventionService {
    suspend fun list(tenantId: String, filters: InterventionFilters, page: Int, limit: Int): PagedResponse<Intervention>

    suspend fun get(tenantId: String, id: UUID): Intervention

    suspend fun create(tenantId: String, request: CreateInterventionRequest): Intervention

    suspend fun update(tenantId: String, id: UUID, request: UpdateInterventionRequest): Intervention

    suspend fun changeStatus(tenantId: String, id: UUID, status: InterventionStatus, outcome: String?): Intervention

    suspend fun assign(tenantId: String, id: UUID, extensionWorkerId: UUID?): Intervention
}

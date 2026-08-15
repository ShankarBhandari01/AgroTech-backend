package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.modules.dashboard.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.domain.model.Intervention

interface DashboardService {
    suspend fun createIntervention(tenantIdStr: String, request: CreateInterventionRequest): Intervention
}

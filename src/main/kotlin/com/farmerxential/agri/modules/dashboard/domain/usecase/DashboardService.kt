package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.dashboard.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import org.springframework.stereotype.Service
import java.time.LocalDate

interface DashboardService {
    suspend fun createIntervention(tenantIdStr: String, request: CreateInterventionRequest): Intervention
}

/** Tenant settings used to live here too — moved to TenantSettingsService (modules/tenant/service), a tenant concern, not a dashboard one. */
@Service
class DashboardServiceImpl(
    private val interventionRepository: InterventionRepositoryPort,
    private val tenantResolver: TenantResolver
) : DashboardService {

    override suspend fun createIntervention(tenantIdStr: String, request: CreateInterventionRequest): Intervention {
        val tenantUuid = resolveTenantOrThrow(tenantIdStr)
        return interventionRepository.save(
            Intervention(
                tenantId = tenantUuid,
                title = request.title,
                regionId = request.regionId,
                extensionWorkerId = request.extensionWorkerId,
                type = request.type,
                status = request.status ?: "pending",
                scheduledDate = request.scheduledDate ?: LocalDate.now().toString(),
                notes = request.notes,
                outcome = request.outcome
            )
        )
    }

    private suspend fun resolveTenantOrThrow(tenantIdStr: String) =
        tenantResolver.resolve(tenantIdStr)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdStr")
}

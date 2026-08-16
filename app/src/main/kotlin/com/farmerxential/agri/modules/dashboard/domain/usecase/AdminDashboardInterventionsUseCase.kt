package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.dashboard.dto.response.InterventionItem
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component

@Component
class AdminDashboardInterventionsUseCase(
    private val interventionRepository: InterventionRepositoryPort,
    private val userRepository: UserRepositoryPort,
    private val tenantResolver: TenantResolver
) {
    suspend fun execute(tenantId: String): List<InterventionItem> {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return emptyList()
        val interventions = interventionRepository.findAllForTenant(tenantUuid).toList()

        val workerIds = interventions.mapNotNull { it.extensionWorkerId }.distinct()
        val workerNames = if (workerIds.isEmpty()) {
            emptyMap()
        } else {
            userRepository.findAllById(workerIds)
                .map { it.id to "${it.firstName} ${it.lastName}" }
                .toList()
                .toMap()
        }

        return interventions.map { intervention ->
            InterventionItem(
                id = intervention.id.toString(),
                title = intervention.title,
                assignedTo = intervention.extensionWorkerId?.let { workerNames[it] } ?: "Unassigned",
                interventionType = intervention.type,
                // The wire spelling, unchanged: this endpoint has always sent "in_progress", and
                // the enum's Kotlin name (IN_PROGRESS) must not leak out through a toString().
                status = intervention.status.wire,
                date = intervention.scheduledDate?.toString() ?: intervention.createdAt.toString()
            )
        }
    }
}

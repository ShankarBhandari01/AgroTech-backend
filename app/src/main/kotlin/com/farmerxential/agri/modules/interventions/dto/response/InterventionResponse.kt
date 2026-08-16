package com.farmerxential.agri.modules.interventions.dto.response

import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/**
 * The intervention row, ids and all — deliberately WITHOUT the worker's or region's name.
 *
 * Resolving those means reading `users` and `regions`, and this module depends on no other module
 * (the architecture ledger's `interventions ->` set is empty and only shrinks). The screens that
 * want names already fetch the worker and region lists for their filters, so they join client-side;
 * the dashboard's own `InterventionItem` keeps resolving names where the `dashboard -> users` edge
 * already exists.
 *
 * `tenantId` is dropped: the caller's token decided it, so echoing it back says nothing.
 */
data class InterventionResponse(
    val id: UUID?,
    val title: String,
    val type: String,
    val status: InterventionStatus,
    val regionId: UUID?,
    val extensionWorkerId: UUID?,
    val scheduledDate: LocalDate?,
    val notes: String?,
    val outcome: String?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime
) {
    companion object {
        fun from(intervention: Intervention) = InterventionResponse(
            id = intervention.id,
            title = intervention.title,
            type = intervention.type,
            status = intervention.status,
            regionId = intervention.regionId,
            extensionWorkerId = intervention.extensionWorkerId,
            scheduledDate = intervention.scheduledDate,
            notes = intervention.notes,
            outcome = intervention.outcome,
            createdAt = intervention.createdAt,
            updatedAt = intervention.updatedAt
        )
    }
}

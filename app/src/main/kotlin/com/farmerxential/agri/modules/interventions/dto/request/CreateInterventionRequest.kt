package com.farmerxential.agri.modules.interventions.dto.request

import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import jakarta.validation.constraints.NotBlank
import java.time.LocalDate
import java.util.UUID

data class CreateInterventionRequest(
    @field:NotBlank(message = "Title is required")
    val title: String,

    val regionId: UUID? = null,
    val extensionWorkerId: UUID? = null,

    @field:NotBlank(message = "Type is required")
    val type: String,

    /**
     * Any of the four, not just `pending`: logging a visit that already happened is a real thing
     * admins do, and forcing it in as pending then walking it through two transitions would be
     * theatre. The transition rules govern what happens to a row AFTER it exists.
     */
    val status: InterventionStatus? = null,

    val scheduledDate: LocalDate? = null,
    val notes: String? = null,
    val outcome: String? = null
)

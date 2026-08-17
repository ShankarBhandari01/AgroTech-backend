package com.farmerxential.agri.modules.interventions.dto.request

import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import jakarta.validation.constraints.NotNull

data class UpdateInterventionStatusRequest(
    @field:NotNull(message = "Status must be one of: pending, in_progress, completed, cancelled")
    val status: InterventionStatus? = null,

    /** Optional note recorded with the move — typically what was found, when completing. */
    val outcome: String? = null
)

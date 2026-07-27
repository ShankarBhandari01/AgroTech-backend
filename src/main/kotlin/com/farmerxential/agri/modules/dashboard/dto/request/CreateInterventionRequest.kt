package com.farmerxential.agri.modules.dashboard.dto.request

import jakarta.validation.constraints.NotBlank
import java.util.UUID

data class CreateInterventionRequest(
    @field:NotBlank(message = "Title is required")
    val title: String,

    val regionId: UUID? = null,
    val extensionWorkerId: UUID? = null,

    @field:NotBlank(message = "Type is required")
    val type: String,

    val status: String? = null,
    val scheduledDate: String? = null,
    val notes: String? = null,
    val outcome: String? = null
)

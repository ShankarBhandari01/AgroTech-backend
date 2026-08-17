package com.farmerxential.agri.modules.users.extensionagents.dto.request

import com.fasterxml.jackson.annotation.JsonProperty
import jakarta.validation.constraints.PositiveOrZero
import java.util.UUID

data class UpdateExtensionWorkerRequest(
    val regionId: UUID? = null,
    @JsonProperty("active_cases")
    @field:PositiveOrZero(message = "Active cases must be zero or positive")
    val activeCases: Int? = null
)

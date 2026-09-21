package com.farmerxential.agri.modules.users.extensionagents.dto.request

import com.fasterxml.jackson.annotation.JsonProperty
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero
import java.util.UUID

data class ExtensionWorkerProfileRequest(
    @field:NotNull(message = "Region id is required")
    val regionId: UUID,

    @JsonProperty("active_cases")
    @field:PositiveOrZero(message = "Active cases must be zero or positive")
    val activeCases: Int? = null,

    val specialtyIds: List<UUID>? = null
)

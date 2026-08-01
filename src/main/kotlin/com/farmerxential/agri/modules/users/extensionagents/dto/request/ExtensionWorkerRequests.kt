package com.farmerxential.agri.modules.users.extensionagents.dto.request

import com.fasterxml.jackson.annotation.JsonProperty
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import java.util.UUID

data class ExtensionWorkerProfileRequest(
    @field:NotNull(message = "Region id is required")
    val regionId: UUID,

    @JsonProperty("active_cases")
    @field:PositiveOrZero(message = "Active cases must be zero or positive")
    val activeCases: Int? = null,

    val specialtyIds: List<UUID>? = null
)

data class CreateExtensionWorkerRequest(
    @field:NotBlank(message = "First name is required")
    val firstName: String,

    @field:NotBlank(message = "Last name is required")
    val lastName: String,

    @field:NotBlank(message = "Email is required")
    @field:Email(message = "Email must be a valid address")
    val email: String,

    @field:NotBlank(message = "Phone is required")
    val phone: String,

    val address: String? = null,

    @field:NotBlank(message = "Password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val password: String,

    @field:Valid
    val userProfile: ExtensionWorkerProfileRequest
)

data class UpdateExtensionWorkerRequest(
    val regionId: UUID? = null,
    @JsonProperty("active_cases")
    @field:PositiveOrZero(message = "Active cases must be zero or positive")
    val activeCases: Int? = null
)

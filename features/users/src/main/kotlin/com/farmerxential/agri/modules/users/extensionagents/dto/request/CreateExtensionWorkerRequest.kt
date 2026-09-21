package com.farmerxential.agri.modules.users.extensionagents.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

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

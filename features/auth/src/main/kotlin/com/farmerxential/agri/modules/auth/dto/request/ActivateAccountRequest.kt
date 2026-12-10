package com.farmerxential.agri.modules.auth.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class ActivateAccountRequest(
    @field:NotBlank(message = "Activation token is required")
    val token: String,

    // The password policy belongs here, where a password is CHOSEN — not at login, where a length
    // rule can only reject an existing credential and leak the minimum.
    @field:NotBlank(message = "Password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val password: String
)

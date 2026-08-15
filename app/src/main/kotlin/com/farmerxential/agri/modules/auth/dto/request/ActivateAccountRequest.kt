package com.farmerxential.agri.modules.auth.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/**
 * Redeems an activation or reset link. The token identifies the user, so no email or tenant is
 * asked for — requiring them would let a caller probe which addresses exist, and the token already
 * proves more than an email address ever could.
 */
data class ActivateAccountRequest(
    @field:NotBlank(message = "Activation token is required")
    val token: String,

    // The password policy belongs here, where a password is CHOSEN — not at login, where a length
    // rule can only reject an existing credential and leak the minimum.
    @field:NotBlank(message = "Password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val password: String
)

/**
 * Deliberately thin. It says the account is ready, and nothing about who it belongs to: this
 * endpoint is public, so anything identifying here would be readable by whoever holds the link.
 */
data class ActivateAccountResponse(
    val activated: Boolean,
    val message: String
)

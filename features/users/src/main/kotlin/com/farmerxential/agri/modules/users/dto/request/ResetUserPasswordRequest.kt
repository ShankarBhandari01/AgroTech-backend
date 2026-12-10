package com.farmerxential.agri.modules.users.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/**
 * Admin-initiated password reset. Deliberately NOT a field on [UpdateUserRequest]: a credential
 * change needs its own route so it can carry `users:manage` rather than the `farmers:update` that
 * gates profile edits, and so it never rides along with an ordinary form save. The minimum length
 * matches RegisterUserRequest — a reset must not be a way to set a weaker password than signup allows.
 */
data class ResetUserPasswordRequest(
    @field:NotBlank(message = "New password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val newPassword: String
)

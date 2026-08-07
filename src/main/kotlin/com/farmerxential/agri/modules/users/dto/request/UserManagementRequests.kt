package com.farmerxential.agri.modules.users.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UpdateUserRequest(
    val firstName: String? = null,
    val lastName: String? = null,
    val phone: String? = null,
    val address: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val profilePicture: String? = null,
    // Roles the user should have after this edit. Newly-added roles are assigned and their profile
    // created from [userProfile]; roles left out are NOT revoked here (removal keeps the profile/data).
    val roles: List<String>? = null,
    // Role-agnostic profile blob (farmer demographics + farms, extension region/specialties, office
    // job fields). One merged object like RegisterUserRequest.userProfile — the service coerces it
    // to the right shape for whichever profile(s) the user already has. Kept untyped so a single
    // edit form can update any user type; per-field validation happens per role in the service.
    val userProfile: Map<String, Any?>? = null
)

data class UpdateUserStatusRequest(@field:NotBlank(message = "Status is required") val status: String)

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

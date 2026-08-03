package com.farmerxential.agri.modules.auth.dto.request

import com.farmerxential.agri.core.enums.RoleEnum
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/**
 * Mirrors Nest's RegisterDto<T> — [userProfile] is the role-specific profile payload
 * (UpdateFarmerProfileRequest, an extension-worker profile, etc.). Typed callers (e.g.
 * FarmerService) pass their own profile type directly; the generic /auth/register endpoint
 * instantiates this with a raw Map<String, Any?> since the role (and therefore the concrete
 * profile shape) isn't known until RegisterUserUseCase's switch-case runs.
 */
data class RegisterUserRequest<T>(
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
    val state: String? = null,
    val lga: String? = null,
    // User-level profile picture (storage key) — applies to every user type, not just farmers.
    val profilePicture: String? = null,

    @field:NotBlank(message = "Password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val password: String,

    val roles: List<String> = listOf(RoleEnum.FARMER.name),
    val userProfile: T? = null,
    val createdBy: String? = null
)

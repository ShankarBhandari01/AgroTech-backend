package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.core.enums.TenantType
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

/**
 * Public organisation sign-up. Creates the tenant AND its first OWNER user in one call, because a
 * user has no meaning without an org — that is precisely why the old public /auth/register was
 * wrong: it took its tenant from the X-Tenant header and dropped strangers into whichever tenant
 * that named.
 *
 * Nothing here is trusted for authorisation: the tenant is created PENDING and cannot log in until
 * the platform owner approves it.
 */
data class TenantSignupRequest(
    @field:NotBlank(message = "Organisation name is required")
    @field:Size(max = 255)
    val organisationName: String,

    /** PLATFORM is deliberately not offered — see TenantSignupService. */
    val type: TenantType = TenantType.COMPANY,

    /**
     * The organisation's own contact address — distinct from [email], which is the person signing
     * up. It becomes the Reply-To on mail sent to their staff, so a reply reaches the organisation
     * rather than a no-reply mailbox.
     */
    @field:Email(message = "Please enter a valid organisation email address")
    val organisationEmail: String? = null,

    /** Where the organisation operates. Free text — not geocoded, not used for scoping. */
    val location: String? = null,

    @field:NotBlank(message = "First name is required")
    val firstName: String,

    @field:NotBlank(message = "Last name is required")
    val lastName: String,

    @field:NotBlank(message = "Email address is required")
    @field:Email(message = "Please enter a valid email address")
    val email: String,

    @field:NotBlank(message = "Phone number is required")
    val phone: String,

    // The policy for CHOOSING a password lives here, at sign-up — not at login, where a length rule
    // only rejects existing credentials and leaks the minimum.
    @field:NotBlank(message = "Password is required")
    @field:Size(min = 8, message = "Password must be at least 8 characters")
    val password: String
)

/** What the sign-up returns. Deliberately thin — no ids or tokens for an unapproved org. */
data class TenantSignupResponse(
    val organisationName: String,
    val status: String,
    val message: String
)

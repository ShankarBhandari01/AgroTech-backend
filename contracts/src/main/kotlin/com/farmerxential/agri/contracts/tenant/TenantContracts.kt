package com.farmerxential.agri.contracts.tenant

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID

/**
 * What one feature is allowed to know about another.
 *
 * `contracts` exists because `auth` and `tenant` genuinely need each other: provisioning an
 * organisation has to create its owner user, and authenticating a user has to check their
 * organisation is allowed to log in. Neither side is misplaced, so neither could simply move — the
 * earlier cycles in this migration were both fixed by relocating code, and this is the first one
 * that was not.
 *
 * The rule that keeps this package from becoming a dumping ground: `contracts` may depend on the
 * foundation and on nothing else, and it carries only what a SECOND module actually consumes.
 * `tenant` keeps its own richer `Tenant`, `TenantSettings` and ports for its own use; what appears
 * here is the far smaller shape `auth` reads.
 */

/** A tenant as a non-tenant feature sees it: enough to gate a login and to build a reference number. */
data class TenantBrief(
    val id: UUID,
    val code: String,
    val status: TenantStatus,
    /** The organisation's display name and reply-to, used as the sender identity on its messages. */
    val name: String? = null,
    val email: String? = null,
)

/**
 * The per-tenant policy values other features act on. Absent (null from [TenantDirectory.policyFor])
 * means the tenant has no settings row, which every caller reads as "use the platform default" —
 * deliberately distinct from a row that happens to hold default values.
 */
data class TenantPolicy(
    val autoApproveFarmers: Boolean,
    val sessionTimeoutMins: Int,
)

/** Read-only tenant lookups for features that are not `tenant`. Implemented by the tenant module. */
interface TenantDirectory {
    suspend fun findTenant(tenantId: UUID): TenantBrief?
    suspend fun policyFor(tenantId: UUID): TenantPolicy?
}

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
    val password: String,
)

/** What the sign-up returns. Deliberately thin — no ids or tokens for an unapproved org. */
data class TenantSignupResponse(
    val organisationName: String,
    val status: String,
    val message: String,
)

/**
 * The sign-up operation itself, so the controller hosting `POST /auth/tenant-signup` does not have
 * to name a type inside the tenant module. Implemented by the tenant module.
 */
interface TenantSignup {
    suspend fun signup(request: TenantSignupRequest): TenantSignupResponse
}

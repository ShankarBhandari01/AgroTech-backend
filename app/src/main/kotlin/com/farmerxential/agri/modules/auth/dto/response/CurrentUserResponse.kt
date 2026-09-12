package com.farmerxential.agri.modules.auth.dto.response

import com.farmerxential.agri.contracts.identity.AccountKind

/**
 * Backs GET /auth/me. Mirrors the Drizzle `with: { tenant, roles: { role: { rolePermissions:
 * { permission } } }, extensionWorker: { region, specialties: { specialty } }, farmer: { region },
 * officeProfile }` join Nest uses — but assembled in a single Postgres function
 * (get_current_user_profile) rather than N sequential repository calls.
 */
data class CurrentUserResponse(
    val userId: String,
    val email: String?,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val status: String,
    val referenceNo: String?,
    val tenant: TenantSummary?,
    /**
     * Whether this account runs the platform, runs one organisation, or works inside one.
     *
     * Derived from the tenant's type and the account's roles every time it is asked for — see
     * [com.farmerxential.agri.contracts.identity.AccountKind] for why it is not a role and cannot
     * be. Clients read this instead of re-deriving "is an owner" from a role name, which does not
     * distinguish the operator of the estate from the owner of any customer on it.
     */
    val accountKind: AccountKind,
    val roles: List<RoleWithPermissions>,
    val extensionWorkerProfile: ExtensionWorkerProfileSummary?,
    val farmerProfile: FarmerProfileSummary?,
    val officeProfile: OfficeProfileSummary?
)
